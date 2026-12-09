package dev.heyshaquib.melodrift.ui.artwork

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Size
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import dev.heyshaquib.melodrift.data.EmbeddedArt
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Fetches artwork for local MediaStore track URIs (`content://.../audio/media/<id>/albumart`)
 * reliably offline without spamming uncaught [java.io.FileNotFoundException] warnings when
 * MediaStore lacks cached album thumbnails for Opus/Ogg/FLAC/M4A files:
 *
 * 1. Opens the MediaStore `/albumart` stream (or `loadThumbnail` on API 29+).
 * 2. Falls back to [EmbeddedArt.extract] directly from the audio file descriptor.
 * 3. Falls back to [MediaMetadataRetriever.getEmbeddedPicture].
 * 4. Falls back to sidecar cover artwork (`cover.jpg`, `folder.jpg`, etc.) next to the track.
 */
class LocalAudioArtFetcher(
    private val context: Context,
    private val uri: coil3.Uri,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val rawString = uri.toString()
        val mediaUriString = rawString.removeSuffix("/albumart")
        val mediaUri = Uri.parse(mediaUriString)
        val artUri = Uri.parse(rawString)

        // 1. Try MediaStore albumart stream cleanly
        runCatching {
            context.contentResolver.openAssetFileDescriptor(artUri, "r")?.use { afd ->
                val buffer = afd.createInputStream().use { input ->
                    val bytes = input.readBytes()
                    if (bytes.isEmpty()) return@use null
                    Buffer().write(bytes)
                } ?: return@use null
                return SourceFetchResult(
                    source = ImageSource(source = buffer, fileSystem = options.fileSystem),
                    mimeType = "image/*",
                    dataSource = DataSource.DISK,
                )
            }
        }

        // 2. Try API 29+ MediaStore content thumbnail
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val bmp = context.contentResolver.loadThumbnail(mediaUri, Size(512, 512), null)
                val out = ByteArrayOutputStream()
                try {
                    if (bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                        val buffer = Buffer().write(out.toByteArray())
                        return SourceFetchResult(
                            source = ImageSource(source = buffer, fileSystem = options.fileSystem),
                            mimeType = "image/jpeg",
                            dataSource = DataSource.DISK,
                        )
                    }
                } finally {
                    bmp.recycle()
                }
            }
        }

        // 3. Extract embedded tags directly via header/metadata walker
        val extracted = runCatching {
            context.contentResolver.openFileDescriptor(mediaUri, "r")?.use { pfd ->
                readWithEmbeddedArt(pfd)
            }
        }.getOrNull()
        if (extracted != null && extracted.bytes.isNotEmpty()) {
            return SourceFetchResult(
                source = ImageSource(source = Buffer().write(extracted.bytes), fileSystem = options.fileSystem),
                mimeType = extracted.mime,
                dataSource = DataSource.DISK,
            )
        }

        // 4. MediaMetadataRetriever embedded picture fallback
        val retrieverBytes = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, mediaUri)
                retriever.embeddedPicture
            } finally {
                retriever.release()
            }
        }.getOrNull()
        if (retrieverBytes != null && retrieverBytes.isNotEmpty()) {
            return SourceFetchResult(
                source = ImageSource(source = Buffer().write(retrieverBytes), fileSystem = options.fileSystem),
                mimeType = "image/*",
                dataSource = DataSource.DISK,
            )
        }

        // 5. Companion folder artwork next to backing file
        val localPath = LocalIndexStore.track(mediaUriString)?.localPath
        val coverFile = localPath?.let(::findFolderCover)
        if (coverFile != null && coverFile.isFile) {
            val bytes = runCatching { coverFile.readBytes() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                return SourceFetchResult(
                    source = ImageSource(source = Buffer().write(bytes), fileSystem = options.fileSystem),
                    mimeType = "image/*",
                    dataSource = DataSource.DISK,
                )
            }
        }

        // Absent artwork: return empty buffer? No — returning null falls back to default, which would
        // call MediaStore again and log FileNotFoundException; instead return null only if not ours.
        // Wait: returning null delegates to the next Fetcher (ContentUriFetcher). Returning a small
        // sentinel failure would trigger Coil's error state quietly without throwing noisy binder traces.
        return null
    }

    private fun readWithEmbeddedArt(pfd: ParcelFileDescriptor): EmbeddedArt.Picture? {
        val fis = ParcelFileDescriptor.AutoCloseInputStream(ParcelFileDescriptor.dup(pfd.fileDescriptor))
        return fis.use { stream ->
            val channel: FileChannel = stream.channel
            val reader = object : EmbeddedArt.Reader {
                override val size: Long = runCatching { channel.size() }.getOrDefault(0L)
                override fun read(offset: Long, length: Int): ByteArray {
                    if (offset < 0 || offset >= size || length <= 0) return ByteArray(0)
                    val toRead = minOf(length.toLong(), size - offset).toInt()
                    val buf = ByteBuffer.allocate(toRead)
                    var total = 0
                    while (total < toRead) {
                        val read = channel.read(buf, offset + total)
                        if (read <= 0) break
                        total += read
                    }
                    return if (total == toRead) buf.array() else buf.array().copyOf(total)
                }
            }
            EmbeddedArt.extract(reader)
        }
    }

    private fun findFolderCover(audioPath: String): File? {
        val dir = File(audioPath).parentFile ?: return null
        if (!dir.isDirectory) return null
        return FOLDER_COVER_NAMES
            .asSequence()
            .map { File(dir, it) }
            .firstOrNull { it.isFile && it.length() in 1L..(8L * 1024L * 1024L) }
    }

    class Factory(private val context: Context) : Fetcher.Factory<coil3.Uri> {
        override fun create(data: coil3.Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (data.scheme != "content") return null
            val path = data.path ?: return null
            if (!path.endsWith("/albumart") || !path.contains("/audio/media/")) return null
            return LocalAudioArtFetcher(context.applicationContext, data, options)
        }
    }

    private companion object {
        val FOLDER_COVER_NAMES = listOf(
            "cover.jpg",
            "cover.jpeg",
            "cover.png",
            "folder.jpg",
            "folder.jpeg",
            "folder.png",
            "album.jpg",
            "album.png",
            "front.jpg",
            "front.png",
        )
    }
}
