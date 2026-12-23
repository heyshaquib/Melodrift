package dev.heyshaquib.melodrift.ui.artwork

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.util.Size
import androidx.core.net.toUri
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
 * reliably offline without spamming uncaught [java.io.FileNotFoundException] or Media3
 * bitmap decode warnings when MediaStore lacks cached thumbnails for FLAC/Opus/Ogg/M4A files:
 *
 * 1. Extracts embedded artwork directly via pure-Kotlin [EmbeddedArt] (ID3/FLAC/MP4/Ogg).
 * 2. Checks companion folder cover artwork (`cover.jpg`, `folder.jpg`, etc.).
 * 3. Falls back to MediaStore `/albumart` stream and `loadThumbnail` (cached negatively per session).
 * 4. Calls [MediaMetadataRetriever.getEmbeddedPicture] only when the container isn't one [EmbeddedArt] parses.
 */
class LocalAudioArtFetcher(
    private val context: Context,
    private val uri: coil3.Uri,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult {
        val artUri = uri.toString().toUri()
        val resolved = LocalArtworkResolver.resolveBytes(context, artUri)
            ?: throw AbsentLocalArtworkException

        return SourceFetchResult(
            source = ImageSource(source = Buffer().write(resolved.bytes), fileSystem = options.fileSystem),
            mimeType = resolved.mimeType,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<coil3.Uri> {
        override fun create(data: coil3.Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            if (!isLocalAudioArtPath(data.scheme, data.path)) return null
            return LocalAudioArtFetcher(context.applicationContext, data, options)
        }
    }
}

/** Pure string check safe for unit tests without Android [Uri] or [LruCache] initialization. */
internal fun isLocalAudioArtUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val qIdx = url.indexOf('?')
    val clean = if (qIdx >= 0) url.substring(0, qIdx) else url
    return clean.startsWith("content://") &&
        clean.contains("/audio/media/") &&
        clean.endsWith("/albumart")
}

private fun isLocalAudioArtPath(scheme: String?, path: String?): Boolean {
    if (scheme != "content") return false
    if (path == null) return false
    return path.endsWith("/albumart") && path.contains("/audio/media/")
}

/** Suppresses stack traces so missing local art settles quietly without crashing Media3's bitmap transforms or falling through to ContentUriFetcher. */
internal object AbsentLocalArtworkException : RuntimeException("No local album art found", null, true, false)

/**
 * Shared offline resolver used by both Coil ([LocalAudioArtFetcher]) and Media3's session/notification
 * [androidx.media3.common.util.BitmapLoader].
 */
internal object LocalArtworkResolver {

    data class ResolvedBytes(val bytes: ByteArray, val mimeType: String)

    private const val NEGATIVE_TTL_MS = 60_000L
    private const val POSITIVE_CACHE_KB = 8 * 1024
    private val negativeCache = LruCache<String, Long>(512)
    private val positiveCache = object : LruCache<String, ResolvedBytes>(POSITIVE_CACHE_KB) {
        override fun sizeOf(key: String, value: ResolvedBytes): Int =
            (value.bytes.size / 1024).coerceAtLeast(1)
    }

    private val FOLDER_COVER_NAMES = listOf(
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

    fun isLocalAudioArtUri(uri: Uri): Boolean = isLocalAudioArtPath(uri.scheme, uri.path)

    fun isKnownMissing(uri: Uri?): Boolean {
        if (uri == null || !isLocalAudioArtUri(uri)) return false
        val cachedMissAt = negativeCache.get(uri.toString()) ?: return false
        return System.currentTimeMillis() - cachedMissAt < NEGATIVE_TTL_MS
    }

    fun warmPresence(context: Context, artUriStrings: Iterable<String>) {
        for (raw in artUriStrings) {
            if (!isLocalAudioArtUrl(raw)) continue
            if (positiveCache.get(raw) != null) continue
            val uri = runCatching { raw.toUri() }.getOrNull() ?: continue
            if (isKnownMissing(uri)) continue
            resolveBytes(context, uri)
        }
    }

    fun resolveBitmap(context: Context, artUri: Uri, maxSizePx: Int): Bitmap? {
        val resolved = resolveBytes(context, artUri) ?: return null
        return decodeSampledBitmap(resolved.bytes, maxSizePx)
    }

    fun resolveBytes(context: Context, artUri: Uri): ResolvedBytes? {
        val rawString = artUri.toString()
        positiveCache.get(rawString)?.let { return it }
        val cachedMissAt = negativeCache.get(rawString)
        if (cachedMissAt != null && System.currentTimeMillis() - cachedMissAt < NEGATIVE_TTL_MS) {
            return null
        }

        val mediaUriString = rawString.removeSuffix("/albumart")
        val mediaUri = mediaUriString.toUri()

        // 1. Pure-Kotlin tag extraction (ID3, FLAC, MP4, Ogg/Opus) without native retriever noise
        var handledByEmbeddedArt = false
        val extracted = runCatching {
            context.contentResolver.openFileDescriptor(mediaUri, "r")?.use { pfd ->
                readWithEmbeddedArt(pfd) { handled -> handledByEmbeddedArt = handled }
            }
        }.getOrNull()
        if (extracted != null && extracted.bytes.isNotEmpty()) {
            val result = ResolvedBytes(extracted.bytes, extracted.mime)
            negativeCache.remove(rawString)
            positiveCache.put(rawString, result)
            return result
        }

        // 2. Companion folder artwork next to backing file
        val localPath = LocalIndexStore.track(mediaUriString)?.localPath
        val coverFile = localPath?.let(::findFolderCover)
        if (coverFile != null && coverFile.isFile) {
            val bytes = runCatching { coverFile.readBytes() }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                val result = ResolvedBytes(bytes, "image/*")
                negativeCache.remove(rawString)
                positiveCache.put(rawString, result)
                return result
            }
        }

        // 3. MediaStore cached thumbnail & stream fallback
        if (!handledByEmbeddedArt) {
            runCatching {
                val afd = context.contentResolver.openAssetFileDescriptor(artUri, "r")
                if (afd != null) {
                    try {
                        val bytes = afd.createInputStream().use { it.readBytes() }
                        if (bytes.isNotEmpty()) {
                            val result = ResolvedBytes(bytes, "image/*")
                            negativeCache.remove(rawString)
                            positiveCache.put(rawString, result)
                            return result
                        }
                    } finally {
                        afd.close()
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    val bmp = context.contentResolver.loadThumbnail(mediaUri, Size(512, 512), null)
                    val out = ByteArrayOutputStream()
                    try {
                        if (bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                            val bytes = out.toByteArray()
                            if (bytes.isNotEmpty()) {
                                val result = ResolvedBytes(bytes, "image/jpeg")
                                negativeCache.remove(rawString)
                                positiveCache.put(rawString, result)
                                return result
                            }
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
            }

            // 4. MediaMetadataRetriever fallback only for containers EmbeddedArt does not parse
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
                val result = ResolvedBytes(retrieverBytes, "image/*")
                negativeCache.remove(rawString)
                positiveCache.put(rawString, result)
                return result
            }
        }

        negativeCache.put(rawString, System.currentTimeMillis())
        return null
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxSizePx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return null

        var sampleSize = 1
        val target = maxSizePx.coerceAtLeast(64)
        while ((width / sampleSize) > target * 2 || (height / sampleSize) > target * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun readWithEmbeddedArt(
        pfd: ParcelFileDescriptor,
        onContainerKnown: (Boolean) -> Unit,
    ): EmbeddedArt.Picture? {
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
            val magic = reader.read(0, 12)
            onContainerKnown(isSupportedContainerMagic(magic))
            EmbeddedArt.extract(reader)
        }
    }

    private fun isSupportedContainerMagic(magic: ByteArray): Boolean {
        if (magic.size < 12) return false
        return (magic[0] == 'I'.code.toByte() && magic[1] == 'D'.code.toByte() && magic[2] == '3'.code.toByte()) ||
            (magic[0] == 'f'.code.toByte() && magic[1] == 'L'.code.toByte() &&
                magic[2] == 'a'.code.toByte() && magic[3] == 'C'.code.toByte()) ||
            (magic[4] == 'f'.code.toByte() && magic[5] == 't'.code.toByte() &&
                magic[6] == 'y'.code.toByte() && magic[7] == 'p'.code.toByte()) ||
            (magic[0] == 'O'.code.toByte() && magic[1] == 'g'.code.toByte() &&
                magic[2] == 'g'.code.toByte() && magic[3] == 'S'.code.toByte())
    }

    private fun findFolderCover(audioPath: String): File? {
        val dir = File(audioPath).parentFile ?: return null
        if (!dir.isDirectory) return null
        return FOLDER_COVER_NAMES
            .asSequence()
            .map { File(dir, it) }
            .firstOrNull { it.isFile && it.length() in 1L..(8L * 1024L * 1024L) }
    }
}
