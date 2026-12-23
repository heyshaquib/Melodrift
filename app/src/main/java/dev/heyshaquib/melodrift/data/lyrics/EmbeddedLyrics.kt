package dev.heyshaquib.melodrift.data.lyrics

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import dev.heyshaquib.melodrift.data.DebugLog as Log
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/**
 * The lyrics already sitting inside a downloaded file.
 *
 * The read side of what the download path wrote — see `MediaTagger`, and the
 * three taggers under it. A track that was downloaded had its lyrics fetched
 * once, at download time, and written into the file; asking four servers for
 * them again every time it is played is a network round trip to arrive at a
 * string that is already on disk, and it is the reason a downloaded song showed
 * nothing at all with the connection off.
 *
 * Two fields are read, in this order:
 *
 *  - `BITCHORD_LYRICS`, this app's own, holding the "enhanced" A2 form with the
 *    word timings intact — see [toEnhancedLrc].
 *  - the container's standard lyrics field, holding plain `[mm:ss.xx]` LRC.
 *
 * The second is what every other player reads and what older downloads have,
 * so it is the fallback rather than the exception. Preferring the first is what
 * keeps a downloaded song lighting up word by word instead of a line at a time.
 *
 * Never throws. A file that isn't one of the three containers, or is one and
 * has no lyrics in it, is a null — the caller falls back to the network, which
 * is exactly what it did before this existed.
 *
 * ### Offline packages
 *
 * One kind of download has no container to have been written into: an HLS or
 * DASH stream is saved as a directory of fMP4 segments behind a playlist, and
 * its `localUri` points at that playlist. `OfflineHls` and `OfflineDash` write
 * the lyrics beside it as a `lyrics.lrc` sidecar for exactly that reason — so
 * [sidecar] is tried first, and a package's lyrics come back the same shape as
 * a tagged file's. Without it those tracks fetched their lyrics from the
 * network on every play and showed none at all offline, which is the failure
 * this whole object exists to prevent.
 */
object EmbeddedLyrics {

    private const val TAG = "Melodrift"

    /**
     * Most bytes worth pulling to find a tag.
     *
     * A cap rather than a size: this reads whatever region of the file holds
     * the metadata, and that region is small in all three containers — but its
     * length is stated *by the file*, so a corrupt or hostile one could claim
     * any number at all. `LyricsTag` caps what it writes at 64k, so anything
     * past this is not a tag this app produced.
     */
    private const val MAX_TAG_BYTES = 8 * 1024 * 1024

    data class LocalLyricsHit(
        val source: LyricsSource,
        val lines: List<LyricLine>,
        val label: String,
    )

    data class LocalLyricsOptions(
        val imported: LocalLyricsHit? = null,
        val sidecar: LocalLyricsHit? = null,
        val embedded: LocalLyricsHit? = null,
    ) {
        fun forSource(source: LyricsSource): LocalLyricsHit? = when (source) {
            LyricsSource.LOCAL_FILE -> imported ?: sidecar
            LyricsSource.EMBEDDED -> embedded
            else -> null
        }

        fun best(
            allowed: Set<LyricsSource> = LyricsSource.entries.toSet(),
            order: List<LyricsSource> = LyricsSource.entries,
            prioritizeSyllableSync: Boolean = false,
        ): LocalLyricsHit? {
            if (imported != null && LyricsSource.LOCAL_FILE in allowed) return imported
            val candidates = order.distinct().filter { it in allowed }.mapNotNull { forSource(it) }
            if (candidates.isEmpty()) return null
            if (!prioritizeSyllableSync) {
                return candidates.firstOrNull { isSynced(it.lines) } ?: candidates.first()
            }
            return candidates.firstOrNull { hit -> hit.lines.any { it.isWordSynced } }
                ?: candidates.firstOrNull { isSynced(it.lines) }
                ?: candidates.first()
        }
    }

    /**
     * Resolves user-imported, sibling sidecar (.ttml/.lrc/.txt), and embedded tag
     * lyrics for a local track on [Dispatchers.IO].
     */
    suspend fun resolveLocalOptions(
        context: Context,
        uriString: String,
        localPathHint: String? = null,
    ): LocalLyricsOptions = withContext(Dispatchers.IO) {
        val importedEntity = LocalIndexStore.lyrics(uriString)
        val imported = importedEntity?.importedRaw
            ?.let(::linesOf)
            ?.withBackgroundVocals()
            ?.let { lines ->
                LocalLyricsHit(
                    source = LyricsSource.LOCAL_FILE,
                    lines = lines,
                    label = importedEntity.importedLabel ?: "Imported file",
                )
            }

        val uri = uriString.toUri()
        val sidecarHit = runCatching { readSidecar(context, uri, localPathHint) }
            .onFailure { Log.d(TAG, "no sidecar lyrics for $uriString: ${it.message}") }
            .getOrNull()
            ?.let { (raw, name) ->
                linesOf(raw)?.withBackgroundVocals()?.let { lines ->
                    LocalLyricsHit(
                        source = LyricsSource.LOCAL_FILE,
                        lines = lines,
                        label = name,
                    )
                }
            }

        val embeddedHit = runCatching { open(context, uri)?.use { fromBytes(it.readAtMost(MAX_TAG_BYTES)) } }
            .onFailure { Log.d(TAG, "no embedded lyrics in $uriString: ${it.message}") }
            .getOrNull()
            ?.let(::linesOf)
            ?.withBackgroundVocals()
            ?.let { lines ->
                LocalLyricsHit(
                    source = LyricsSource.EMBEDDED,
                    lines = lines,
                    label = "Embedded tags",
                )
            }

        LocalLyricsOptions(
            imported = imported,
            sidecar = sidecarHit,
            embedded = embeddedHit,
        )
    }

    /**
     * The best local lyrics for [uriString], or null when none exist.
     */
    suspend fun forUri(context: Context, uriString: String): List<LyricLine>? =
        resolveLocalOptions(context, uriString, LocalIndexStore.track(uriString)?.localPath)
            .best()
            ?.lines

    /** Extracts and validates a 12-character ISRC tag from a local audio file URI, if present. */
    suspend fun readIsrc(context: Context, uriString: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = uriString.toUri()
            val head = open(context, uri)?.use { it.readAtMost(MAX_TAG_BYTES) } ?: return@runCatching null
            isrcFromBytes(head)?.let { return@runCatching it }
            if (head.isMp4() && topLevelBox(head, "moov") == null) {
                readMp4MoovBoxSeekable(context, uri)?.let { moov ->
                    return@runCatching mp4IsrcFromMoov(moov, 0, moov.size)?.let(::normalizeIsrc)
                }
            } else if (head.startsWith(MATROSKA_MAGIC)) {
                readMatroskaTailSeekable(context, uri)?.let { tail ->
                    return@runCatching normalizeIsrc(matroskaIsrc(tail))
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Decodes [bytes] using BOM detection and strict UTF-8 validation, falling
     * back to Windows-1252 / ISO-8859-1 so legacy LRC files never turn to tofu.
     */
    internal fun decodeLyricsBytes(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val (charset, offset) = when {
            bytes.size >= 4 &&
                bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() &&
                bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte() ->
                Charset.forName("UTF-32LE") to 4
            bytes.size >= 4 &&
                bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() &&
                bytes[2] == 0xFE.toByte() && bytes[3] == 0xFF.toByte() ->
                Charset.forName("UTF-32BE") to 4
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                Charsets.UTF_8 to 3
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                Charsets.UTF_16LE to 2
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                Charsets.UTF_16BE to 2
            else -> null to 0
        }
        if (charset != null) {
            return String(bytes, offset, bytes.size - offset, charset).takeIf { it.isNotBlank() }
        }
        val strictUtf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
        if (strictUtf8 != null) return strictUtf8.takeIf { it.isNotBlank() }
        return String(bytes, runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1))
            .takeIf { it.isNotBlank() }
    }

    /**
     * [raw] as lines: TTML, Karaoke LRC, Enhanced LRC, standard LRC, or plain
     * unsynced lines. Null when there is nothing to show.
     */
    internal fun linesOf(raw: String): List<LyricLine>? {
        val cleaned = raw.replace("\uFEFF", "").trim()
        if (cleaned.isEmpty()) return null
        if (cleaned.contains("<tt", ignoreCase = true) ||
            cleaned.contains("www.w3.org/ns/ttml", ignoreCase = true)
        ) {
            val ttmlLines = ProviderLyrics.parse(cleaned)
            if (!ttmlLines.isNullOrEmpty()) return ttmlLines
        }
        if (KaraokeLrc.looksLike(cleaned)) {
            val qrc = KaraokeLrc.parse(cleaned).takeIf { lines -> lines.any { it.text.isNotBlank() } }
            if (qrc != null) return qrc
        }
        val offsetTagMs = LRC_OFFSET_TAG.find(cleaned)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val enhanced = EnhancedLrc.parse(cleaned).takeIf { lines -> lines.any { it.isWordSynced && it.text.isNotBlank() } }
        val synced = enhanced ?: LrcParser.parseLrc(cleaned).takeIf { lines -> lines.any { it.text.isNotBlank() } }
        if (synced != null) {
            return if (offsetTagMs == 0L) {
                synced
            } else {
                synced.map { line -> line.copy(timeMs = (line.timeMs - offsetTagMs).coerceAtLeast(0L)) }
            }
        }
        return cleaned.lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !LRC_ID_TAG.matches(it) }
            .map { LyricLine(0L, it) }.toList().ifEmpty { null }
    }

    /**
     * Whether [lines] carry timing. Only timed lyrics from the file end the
     * lookup; plain ones are a fallback a network source may still beat with
     * synced lines, as every MP3 got before its `USLT` was read.
     */
    fun isSynced(lines: List<LyricLine>): Boolean = lines.any { it.timeMs > 0L }

    /**
     * Discovers sibling `.ttml`, `.lrc`, or `.txt` files beside [uri] via direct
     * filesystem access or persisted SAF tree grants on scoped storage.
     */
    private fun readSidecar(context: Context, uri: Uri, localPathHint: String?): Pair<String, String>? {
        val resolvedPath = localPathHint?.takeIf { it.isNotBlank() }
            ?: if (uri.scheme == "file") uri.path else resolveMediaStorePath(context, uri)
        if (!resolvedPath.isNullOrBlank()) {
            sidecarFilePair(resolvedPath)?.let { return it }
            readSidecarViaSaf(context, resolvedPath)?.let { return it }
        }
        return null
    }

    private fun resolveMediaStorePath(context: Context, uri: Uri): String? {
        if (uri.authority != MediaStore.AUTHORITY) return null
        return runCatching {
            val cursor = context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
                ?: return@runCatching null
            try {
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            } finally {
                cursor.close()
            }
        }.getOrNull()
    }

    /** Returns (decodedContent, fileName) for sibling sidecars on disk. */
    internal fun sidecarFilePair(path: String?): Pair<String, String>? {
        val target = path?.let(::File) ?: return null
        val parent = target.parentFile ?: return null
        if (!parent.isDirectory) return null
        val candidates = if (target.name.endsWith(".m3u8", ignoreCase = true)) {
            listOf("lyrics.lrc")
        } else {
            sidecarCandidateNames(target.name)
        }
        for (name in candidates) {
            val file = File(parent, name)
            if (!file.isFile || file.length() !in 1..MAX_TAG_BYTES.toLong()) continue
            val decoded = runCatching { decodeLyricsBytes(file.readBytes()) }.getOrNull()
            if (!decoded.isNullOrBlank()) return decoded to file.name
        }
        return null
    }

    internal fun sidecar(path: String?): String? {
        val playlist = path?.let(::File)?.takeIf { it.name.endsWith(".m3u8", ignoreCase = true) }
            ?: return null
        val file = File(playlist.parentFile ?: return null, "lyrics.lrc")
        if (!file.isFile || file.length() !in 1..MAX_TAG_BYTES.toLong()) return null
        return runCatching { decodeLyricsBytes(file.readBytes()) }
            .onFailure { Log.d(TAG, "could not read $file: ${it.message}") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    internal fun sidecarCandidateNames(audioFileName: String): List<String> {
        val stem = audioFileName.substringBeforeLast('.')
        return listOf(
            "$stem.ttml",
            "$stem.lrc",
            "$audioFileName.lrc",
            "$stem.txt",
        ).distinct()
    }

    private fun readSidecarViaSaf(context: Context, audioPath: String): Pair<String, String>? {
        val normalizedAudio = audioPath.replace('\\', '/')
        val fileName = normalizedAudio.substringAfterLast('/')
        val parentPath = normalizedAudio.substringBeforeLast('/', "")
        val relativeParent = when {
            parentPath.startsWith("/storage/emulated/0/") -> parentPath.removePrefix("/storage/emulated/0/")
            parentPath == "/storage/emulated/0" -> ""
            parentPath.startsWith("/storage/") -> parentPath.removePrefix("/storage/").substringAfter('/', "")
            else -> return null
        }
        val candidateNames = sidecarCandidateNames(fileName)
        val grants = runCatching { context.contentResolver.persistedUriPermissions }.getOrNull() ?: return null
        for (perm in grants) {
            if (!perm.isReadPermission) continue
            val treeUri = perm.uri
            val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: continue
            val treeRel = treeDocId.substringAfter(':', "").trim('/')
            val subPath = when {
                treeRel.isEmpty() -> relativeParent
                relativeParent.equals(treeRel, ignoreCase = true) -> ""
                relativeParent.startsWith("$treeRel/", ignoreCase = true) ->
                    relativeParent.substring(treeRel.length + 1)
                else -> continue
            }
            val segments = subPath.split('/').filter { it.isNotEmpty() }
            var currentDocId = treeDocId
            var navigated = true
            for (segment in segments) {
                currentDocId = findChildDocumentId(context, treeUri, currentDocId, segment, wantDirectory = true) ?: run {
                    navigated = false
                    break
                }
            }
            if (!navigated) continue
            for (name in candidateNames) {
                val docId = findChildDocumentId(context, treeUri, currentDocId, name, wantDirectory = false) ?: continue
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val decoded = runCatching {
                    context.contentResolver.openInputStream(docUri)?.use { input ->
                        decodeLyricsBytes(input.readAtMost(MAX_TAG_BYTES))
                    }
                }.getOrNull()
                if (!decoded.isNullOrBlank()) return decoded to name
            }
        }
        return null
    }

    private fun findChildDocumentId(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        targetName: String,
        wantDirectory: Boolean,
    ): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        return runCatching {
            val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
                ?: return@runCatching null
            try {
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val mime = cursor.getString(mimeIdx) ?: ""
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    if (isDir == wantDirectory && name.equals(targetName, ignoreCase = true)) {
                        return@runCatching cursor.getString(idIdx)
                    }
                }
                null
            } finally {
                cursor.close()
            }
        }.getOrNull()
    }

    /**
     * The raw LRC text in [head], whichever of the three containers it is.
     *
     * Split from [read] so the parsing can be tested against bytes a tagger
     * just produced, without a device or a `Context` in the way — the round
     * trip is the only thing that proves a reader and a writer agree.
     */
    internal fun fromBytes(head: ByteArray): String? {
        val found = when {
            head.startsWith(FLAC_MAGIC) -> flac(head)
            head.startsWith(MATROSKA_MAGIC) -> matroska(head)
            head.isMp4() -> mp4(head)
            head.startsWith(ID3_MAGIC) -> id3(head)
            else -> null
        }
        return found?.takeIf { it.isNotBlank() }
    }

    internal fun isrcFromBytes(head: ByteArray): String? {
        val raw = when {
            head.startsWith(FLAC_MAGIC) -> flacIsrc(head)
            head.startsWith(MATROSKA_MAGIC) -> matroskaIsrc(head)
            head.isMp4() -> mp4Isrc(head)
            head.startsWith(ID3_MAGIC) -> id3Isrc(head)
            else -> null
        }
        return normalizeIsrc(raw)
    }

    internal fun normalizeIsrc(raw: String?): String? = raw
        ?.replace("-", "")
        ?.replace(" ", "")
        ?.trim()
        ?.uppercase(Locale.ROOT)
        ?.takeIf { ISRC_PATTERN.matches(it) }

    private fun open(context: Context, uri: Uri): InputStream? =
        if (uri.scheme == "file") {
            uri.path?.let { File(it).takeIf(File::exists)?.inputStream() }
        } else {
            context.contentResolver.openInputStream(uri)
        }

    // ---- MP4 / M4A ----------------------------------------------------------

    /**
     * The `©lyr` atom's text, or this app's freeform one where it is present.
     *
     * Both live under `moov/udta/meta/ilst`, and the search is scoped to `moov`
     * rather than run over the file: a four-byte pattern turns up in audio data
     * often enough that scanning the whole thing would eventually read a frame
     * as a tag. Inside `moov` the same pattern is a tag or it is nothing.
     */
    private fun mp4(bytes: ByteArray): String? {
        val moov = topLevelBox(bytes, "moov") ?: return null
        // Exclusive, and deliberately so: the lyrics are the last item written
        // into `ilst`, so their value ends exactly on `moov`'s own end — an
        // inclusive bound here rejects the one atom this is looking for.
        val end = moov.last + 1
        return ilstText(bytes, moov.first, end, freeform = true)
            ?: ilstText(bytes, moov.first, end, freeform = false)
    }

    private fun mp4Isrc(bytes: ByteArray): String? {
        val moov = topLevelBox(bytes, "moov") ?: return null
        return mp4IsrcFromMoov(bytes, moov.first, moov.last + 1)
    }

    private fun mp4IsrcFromMoov(bytes: ByteArray, from: Int, endExclusive: Int): String? {
        var at = from
        while (true) {
            val found = bytes.indexOf(FREEFORM_ATOM, at, endExclusive) ?: return null
            val boxStart = found - 4
            if (boxStart >= from) {
                val boxSize = readU32(bytes, boxStart)
                val boxEnd = (boxStart + boxSize).coerceAtMost(endExclusive.toLong()).toInt()
                if (boxSize >= 16 && boxEnd > boxStart + 8) {
                    parseMp4FreeformIsrc(bytes, boxStart + 8, boxEnd)?.let { return it }
                }
            }
            at = found + FREEFORM_ATOM.size
        }
    }

    private fun parseMp4FreeformIsrc(bytes: ByteArray, start: Int, endExclusive: Int): String? {
        var pos = start
        var atomName: String? = null
        var value: String? = null
        while (pos + 8 <= endExclusive) {
            val declared = readU32(bytes, pos)
            if (declared < 8 || pos + declared > endExclusive) break
            val childSize = declared.toInt()
            val childType = String(bytes, pos + 4, 4, Charsets.ISO_8859_1)
            when (childType) {
                "name" -> if (childSize >= 12) {
                    atomName = String(bytes, pos + 12, childSize - 12, Charsets.UTF_8).trim()
                }
                "data" -> {
                    value = dataText(bytes, pos + 4, pos + childSize)
                }
            }
            pos += childSize
        }
        return if (atomName.equals("ISRC", ignoreCase = true)) value else null
    }

    private fun readMp4MoovBoxSeekable(context: Context, uri: Uri): ByteArray? =
        withSeekableChannel(context, uri) { channel ->
            val fileSize = channel.size()
            val header = ByteBuffer.allocate(16)
            var pos = 0L
            while (pos + 8 <= fileSize) {
                header.clear()
                header.limit(8)
                channel.position(pos)
                if (readFully(channel, header) < 8) return@withSeekableChannel null
                val headerArr = header.array()
                val declared = readU32(headerArr, 0)
                val type = String(headerArr, 4, 4, Charsets.ISO_8859_1)
                var headerLen = 8L
                var size = declared
                if (declared == 1L) {
                    if (pos + 16 > fileSize) return@withSeekableChannel null
                    header.clear()
                    channel.position(pos)
                    if (readFully(channel, header) < 16) return@withSeekableChannel null
                    size = readU64(headerArr, 8)
                    headerLen = 16L
                } else if (declared == 0L) {
                    size = fileSize - pos
                }
                if (size < headerLen) return@withSeekableChannel null
                if (type == "moov") {
                    val toRead = size.coerceAtMost(MAX_TAG_BYTES.toLong()).toInt()
                    val buf = ByteBuffer.allocate(toRead)
                    channel.position(pos)
                    readFully(channel, buf)
                    return@withSeekableChannel buf.array()
                }
                pos += size
            }
            null
        }

    private fun readMatroskaTailSeekable(context: Context, uri: Uri): ByteArray? =
        withSeekableChannel(context, uri) { channel ->
            val fileSize = channel.size()
            if (fileSize <= MAX_TAG_BYTES.toLong()) return@withSeekableChannel null
            val tailSize = minOf(MATROSKA_TAIL_BYTES.toLong(), fileSize).toInt()
            val buf = ByteBuffer.allocate(tailSize)
            channel.position(fileSize - tailSize)
            readFully(channel, buf)
            buf.array()
        }

    private fun <T> withSeekableChannel(context: Context, uri: Uri, block: (FileChannel) -> T?): T? {
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File)?.takeIf { it.isFile } ?: return null
            return runCatching {
                RandomAccessFile(file, "r").use { raf -> block(raf.channel) }
            }.getOrNull()
        }
        return runCatching {
            val afd = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return@runCatching null
            try {
                afd.createInputStream().use { stream -> block(stream.channel) }
            } finally {
                afd.close()
            }
        }.getOrNull()
    }

    private fun readFully(channel: FileChannel, buffer: ByteBuffer): Int {
        var total = 0
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer)
            if (n <= 0) break
            total += n
        }
        return total
    }

    /**
     * The bounds of a top-level box, without walking into it.
     *
     * `moov` is not required to come before the audio — a file written without
     * the faststart pass puts it after `mdat` — so this steps box to box rather
     * than assuming a position.
     */
    private fun topLevelBox(bytes: ByteArray, type: String): IntRange? {
        var pos = 0
        while (pos + 8 <= bytes.size) {
            val declared = readU32(bytes, pos)
            var headerLen = 8
            var size = declared
            if (declared == 1L) {
                if (pos + 16 > bytes.size) return null
                size = readU64(bytes, pos + 8)
                headerLen = 16
            } else if (declared == 0L) {
                size = (bytes.size - pos).toLong()
            }
            if (size < headerLen || size > Int.MAX_VALUE) return null
            val end = (pos + size).toInt().coerceAtMost(bytes.size)
            if (String(bytes, pos + 4, 4, Charsets.ISO_8859_1) == type) return pos until end
            pos += size.toInt()
        }
        return null
    }

    /**
     * The text of the lyrics item inside [within].
     *
     * [freeform] picks which of the two: this app's `----` item, whose name is
     * carried in a `name` box beside the value, or the standard `©lyr`, whose
     * four-byte type *is* the name. They are stored differently enough that one
     * search cannot find both.
     */
    private fun ilstText(bytes: ByteArray, from: Int, endExclusive: Int, freeform: Boolean): String? {
        val marker = if (freeform) WORD_LYRICS_FIELD.toByteArray(Charsets.UTF_8) else LYR_ATOM
        var at = from
        while (true) {
            val found = bytes.indexOf(marker, at, endExclusive) ?: return null
            // The value is the first `data` box after the name, in both layouts:
            // a freeform item is mean/name/data, a standard one is type/data.
            val data = bytes.indexOf(DATA_ATOM, found, endExclusive) ?: return null
            dataText(bytes, data, endExclusive)?.let { return it }
            at = found + marker.size
        }
    }

    /**
     * An iTunes `data` box's payload as text.
     *
     * The box is version/flags(4) + locale(4) + the value, and the length in
     * front of it is what says where the value stops — a lyric sheet has
     * newlines in it and nothing else terminates it.
     */
    private fun dataText(bytes: ByteArray, dataAt: Int, endExclusive: Int): String? {
        val start = dataAt - 4
        if (start < 0 || dataAt + 12 > endExclusive) return null
        val size = readU32(bytes, start).toInt()
        if (size <= 16 || start + size > endExclusive) return null
        // Type indicator 1 is UTF-8 text; a cover's 13/14 is the other thing a
        // `data` box holds, and decoding a JPEG as a string is not a lyric.
        if (readU32(bytes, dataAt + 4).toInt() != 1) return null
        return String(bytes, dataAt + 12, start + size - (dataAt + 12), Charsets.UTF_8)
    }

    // ---- FLAC ---------------------------------------------------------------

    /**
     * The `LYRICS` (or [WORD_LYRICS_FIELD]) comment out of the `VORBIS_COMMENT` block.
     *
     * Every length in the block is **little-endian** — it reuses Ogg Vorbis'
     * layout, which is the one part of FLAC that isn't big-endian.
     */
    private fun flac(bytes: ByteArray): String? = flacBlock(bytes) { start, end ->
        vorbisComment(bytes, start, end)
    }

    private fun flacIsrc(bytes: ByteArray): String? = flacBlock(bytes) { start, end ->
        vorbisCommentIsrc(bytes, start, end)
    }

    private fun flacBlock(bytes: ByteArray, onVorbis: (Int, Int) -> String?): String? {
        var pos = FLAC_MAGIC.size
        while (pos + 4 <= bytes.size) {
            val flags = bytes[pos].toInt() and 0xFF
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            val start = pos + 4
            if (start + length > bytes.size) return null
            if (flags and 0x7F == FLAC_VORBIS_COMMENT) {
                return onVorbis(start, start + length)
            }
            if (flags and 0x80 != 0) return null
            pos = start + length
        }
        return null
    }

    private fun walkVorbisComments(
        bytes: ByteArray,
        start: Int,
        end: Int,
        onEntry: (nameUpper: String, value: String) -> Unit,
    ): Boolean {
        var pos = start
        fun u32(): Int? {
            if (pos + 4 > end) return null
            val v = (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 16) or ((bytes[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }
        val vendor = u32() ?: return false
        if (vendor < 0 || pos + vendor > end) return false
        pos += vendor
        val count = u32() ?: return false
        repeat(count.coerceAtMost(4_096)) {
            val length = u32() ?: return true
            if (length < 0 || pos + length > end) return true
            val entry = String(bytes, pos, length, Charsets.UTF_8)
            pos += length
            onEntry(entry.substringBefore('=').uppercase(Locale.ROOT), entry.substringAfter('=', ""))
        }
        return true
    }

    private fun vorbisComment(bytes: ByteArray, start: Int, end: Int): String? {
        var wordSynced: String? = null
        var plain: String? = null
        if (!walkVorbisComments(bytes, start, end) { name, value ->
                if (name == WORD_LYRICS_FIELD && value.isNotBlank() && wordSynced == null) wordSynced = value
                if (name == "LYRICS" && plain == null && value.isNotBlank()) plain = value
            }
        ) return null
        return wordSynced ?: plain
    }

    private fun vorbisCommentIsrc(bytes: ByteArray, start: Int, end: Int): String? {
        var found: String? = null
        walkVorbisComments(bytes, start, end) { name, value ->
            if (name == "ISRC" && found == null && value.isNotBlank()) found = value
        }
        return found
    }

    // ---- Matroska / WebM ----------------------------------------------------

    private fun matroska(bytes: ByteArray): String? {
        matroskaTagValue(bytes, WORD_LYRICS_FIELD)?.let { return it }
        return matroskaTagValue(bytes, "LYRICS")
    }

    private fun matroskaIsrc(bytes: ByteArray): String? =
        matroskaTagValue(bytes, "ISRC") ?: matroskaTagValue(bytes, "isrc")

    private fun matroskaTagValue(bytes: ByteArray, name: String): String? {
        val needle = name.toByteArray(Charsets.US_ASCII)
        var from = 0
        while (true) {
            val at = bytes.indexOf(needle, from, bytes.size) ?: break
            from = at + needle.size
            // The name element's own header sits immediately in front of it:
            // id(2) + a one-byte length for a name this short.
            if (at < 3 || bytes[at - 3] != ID_TAGNAME[0] || bytes[at - 2] != ID_TAGNAME[1]) continue
            if ((bytes[at - 1].toInt() and 0x7F) != needle.size) continue
            val nextTagName = bytes.indexOf(ID_TAGNAME, from, bytes.size) ?: bytes.size
            val nextSimpleTag = bytes.indexOf(ID_SIMPLETAG, from, nextTagName) ?: nextTagName
            val string = bytes.indexOf(ID_TAGSTRING, from, nextSimpleTag) ?: continue
            val size = readVint(bytes, string + 2) ?: continue
            val valueAt = string + 2 + size.width
            if (size.value <= 0 || valueAt + size.value > nextSimpleTag) continue
            val value = String(bytes, valueAt, size.value.toInt(), Charsets.UTF_8)
            if (value.isNotBlank()) return value
        }
        return null
    }

    private class Vint(val value: Long, val width: Int)

    /**
     * An EBML variable-length integer: the highest set bit of the first byte
     * gives the width, and the bits after it are the value.
     */
    private fun readVint(bytes: ByteArray, offset: Int): Vint? {
        if (offset >= bytes.size) return null
        val first = bytes[offset].toInt() and 0xFF
        if (first == 0) return null
        var width = 1
        var mask = 0x80
        while (first and mask == 0) {
            mask = mask shr 1
            width++
        }
        if (offset + width > bytes.size) return null
        var value = (first and mask.inv() and 0xFF).toLong()
        for (i in 1 until width) value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return Vint(value, width)
    }

    // ---- Bytes --------------------------------------------------------------

    /** Reads up to [max] bytes, which is all of a normal file and a prefix of a huge one. */
    private fun InputStream.readAtMost(max: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(max, 1 shl 16))
        val buffer = ByteArray(1 shl 16)
        var total = 0
        while (total < max) {
            val read = read(buffer, 0, minOf(buffer.size, max - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    // ---- MP3 (ID3v2) ---------------------------------------------------------

    /**
     * The first `USLT` frame's text (`ULT` in ID3v2.2): the lyrics field every
     * MP3 tagger writes, and the one other players read (#1020).
     *
     * ponytail: v2.4's per-frame unsynchronisation and compression flags are
     * not undone; such a frame reads as no lyrics, as every MP3 did before.
     */
    private fun id3(head: ByteArray): String? {
        if (head.size < 10) return null
        val major = head[3].toInt()
        if (major !in 2..4) return null
        val flags = head[5].toInt()
        val tagEnd = minOf(head.size, 10 + syncsafe(head, 6))
        // v2.2 and v2.3 may unsynchronise the whole tag: FF 00 stands for FF.
        val bytes = if (flags and 0x80 != 0 && major < 4) deUnsync(head, 10, tagEnd) else head.copyOfRange(10, tagEnd)
        var at = 0
        if (flags and 0x40 != 0 && major >= 3 && bytes.size >= 4) {
            val extSize = if (major == 4) syncsafe(bytes, 0) else readU32(bytes, 0).toInt() + 4
            if (extSize < 0 || extSize > bytes.size) return null
            at += extSize
        }
        val idLength = if (major == 2) 3 else 4
        val headerLength = if (major == 2) 6 else 10
        val usltId = if (major == 2) "ULT" else "USLT"
        val syltId = if (major == 2) "SLT" else "SYLT"
        var bestWordSynced: String? = null
        var bestSylt: String? = null
        var bestUsltSynced: String? = null
        var bestPlain: String? = null
        while (at in 0..bytes.size - headerLength) {
            if (bytes[at] == 0.toByte()) break // padding
            val id = String(bytes, at, idLength, Charsets.ISO_8859_1)
            val size = when (major) {
                2 -> ((bytes[at + 3].toInt() and 0xFF) shl 16) or ((bytes[at + 4].toInt() and 0xFF) shl 8) or
                    (bytes[at + 5].toInt() and 0xFF)
                4 -> syncsafe(bytes, at + 4)
                else -> readU32(bytes, at + 4).toInt()
            }
            val body = at + headerLength
            if (size <= 0 || body + size > bytes.size) break
            if (id == usltId) {
                usltText(bytes, body, body + size)?.let { text ->
                    val parsed = linesOf(text)
                    when {
                        parsed?.any { it.isWordSynced } == true -> if (bestWordSynced == null) bestWordSynced = text
                        parsed != null && isSynced(parsed) -> if (bestUsltSynced == null) bestUsltSynced = text
                        bestPlain == null -> bestPlain = text
                    }
                }
            } else if (id == syltId) {
                syltToLrc(bytes, body, body + size)?.let { lrc ->
                    if (bestSylt == null) bestSylt = lrc
                }
            }
            at = body + size
        }
        return bestWordSynced ?: bestSylt ?: bestUsltSynced ?: bestPlain
    }

    private fun id3Isrc(head: ByteArray): String? {
        if (head.size < 10) return null
        val major = head[3].toInt()
        if (major !in 2..4) return null
        val flags = head[5].toInt()
        val tagEnd = minOf(head.size, 10 + syncsafe(head, 6))
        val bytes = if (flags and 0x80 != 0 && major < 4) deUnsync(head, 10, tagEnd) else head.copyOfRange(10, tagEnd)
        var at = 0
        if (flags and 0x40 != 0 && major >= 3 && bytes.size >= 4) {
            val extSize = if (major == 4) syncsafe(bytes, 0) else readU32(bytes, 0).toInt() + 4
            if (extSize < 0 || extSize > bytes.size) return null
            at += extSize
        }
        val idLength = if (major == 2) 3 else 4
        val headerLength = if (major == 2) 6 else 10
        val tsrcId = if (major == 2) "TRC" else "TSRC"
        val txxxId = if (major == 2) "TXX" else "TXXX"
        while (at in 0..bytes.size - headerLength) {
            if (bytes[at] == 0.toByte()) break
            val id = String(bytes, at, idLength, Charsets.ISO_8859_1)
            val size = when (major) {
                2 -> ((bytes[at + 3].toInt() and 0xFF) shl 16) or ((bytes[at + 4].toInt() and 0xFF) shl 8) or
                    (bytes[at + 5].toInt() and 0xFF)
                4 -> syncsafe(bytes, at + 4)
                else -> readU32(bytes, at + 4).toInt()
            }
            val body = at + headerLength
            if (size <= 0 || body + size > bytes.size) break
            if (id == tsrcId) {
                textFrameString(bytes, body, body + size)?.let { raw ->
                    normalizeIsrc(raw)?.let { return it }
                }
            } else if (id == txxxId) {
                txxxFrameValue(bytes, body, body + size, "ISRC")?.let { raw ->
                    normalizeIsrc(raw)?.let { return it }
                }
            }
            at = body + size
        }
        return null
    }

    private fun textFrameString(bytes: ByteArray, from: Int, until: Int): String? {
        if (until - from < 2) return null
        val charset = when (bytes[from].toInt() and 0xFF) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> return null
        }
        return String(bytes, from + 1, until - (from + 1), charset)
            .split('\u0000')
            .firstOrNull { it.isNotBlank() }
            ?.trim()
    }

    private fun txxxFrameValue(bytes: ByteArray, from: Int, until: Int, targetDesc: String): String? {
        if (until - from < 3) return null
        val charset = when (bytes[from].toInt() and 0xFF) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> return null
        }
        val wide = charset == Charsets.UTF_16 || charset == Charsets.UTF_16BE
        var at = from + 1
        var descEnd = -1
        while (at < until) {
            if (!wide && bytes[at] == 0.toByte()) {
                descEnd = at
                at += 1
                break
            }
            if (wide && at + 1 < until && bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) {
                descEnd = at
                at += 2
                break
            }
            at += if (wide) 2 else 1
        }
        if (descEnd < 0 || at >= until) return null
        val desc = String(bytes, from + 1, descEnd - (from + 1), charset).trim()
        if (!desc.equals(targetDesc, ignoreCase = true)) return null
        return String(bytes, at, until - at, charset).trimEnd('\u0000').trim().takeIf { it.isNotBlank() }
    }

    /** encoding, 3-char language, 1-byte time format (2 = ms), 1-byte content type, terminated desc, then entries. */
    internal fun syltToLrc(bytes: ByteArray, from: Int, until: Int): String? {
        if (until - from < 7) return null
        val encoding = bytes[from].toInt() and 0xFF
        val charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> return null
        }
        val timeFormat = bytes[from + 4].toInt() and 0xFF
        if (timeFormat != 2) return null // 2 = milliseconds
        val contentType = bytes[from + 5].toInt() and 0xFF
        if (contentType != 0 && contentType != 1 && contentType != 2) return null
        val wide = charset == Charsets.UTF_16 || charset == Charsets.UTF_16BE
        var at = from + 6
        // Skip description terminator
        while (at < until) {
            if (!wide && bytes[at] == 0.toByte()) { at += 1; break }
            if (wide && at + 1 < until && bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) { at += 2; break }
            at += if (wide) 2 else 1
        }
        if (at >= until) return null

        val entries = ArrayList<Pair<String, Long>>()
        while (at < until) {
            val textStart = at
            var textEnd = -1
            while (at < until) {
                if (!wide && bytes[at] == 0.toByte()) {
                    textEnd = at
                    at += 1
                    break
                }
                if (wide && at + 1 < until && bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) {
                    textEnd = at
                    at += 2
                    break
                }
                at += if (wide) 2 else 1
            }
            if (textEnd < 0 || at + 4 > until) break
            val text = String(bytes, textStart, textEnd - textStart, charset).trimEnd('\u0000')
            val tsMs = readU32(bytes, at)
            at += 4
            entries += text to tsMs
        }
        if (entries.isEmpty()) return null

        val hasNewlineDelimiters = entries.any { (t, _) -> '\n' in t || '\r' in t }
        if (!hasNewlineDelimiters) {
            return entries.mapNotNull { (t, ms) ->
                val cleaned = t.trim()
                if (cleaned.isEmpty()) null else "${formatLrcTimestamp(ms)}$cleaned"
            }.joinToString("\n").takeIf { it.isNotBlank() }
        }

        val lines = ArrayList<String>()
        var lineStartMs = -1L
        val wordRuns = ArrayList<Pair<Long, String>>()
        fun flushLine() {
            if (lineStartMs >= 0L) {
                val combinedText = wordRuns.joinToString("") { it.second }.trim()
                if (combinedText.isNotEmpty()) {
                    if (wordRuns.size > 1) {
                        val enhanced = buildString {
                            append(formatLrcTimestamp(lineStartMs))
                            wordRuns.forEach { (ms, seg) ->
                                val cleanSeg = seg.replace("\r", "").replace("\n", "")
                                if (cleanSeg.isNotEmpty()) {
                                    append(formatEnhancedTimestamp(ms))
                                    append(cleanSeg)
                                }
                            }
                        }
                        lines += enhanced
                    } else {
                        lines += "${formatLrcTimestamp(lineStartMs)}$combinedText"
                    }
                }
            }
            lineStartMs = -1L
            wordRuns.clear()
        }

        for ((rawText, tsMs) in entries) {
            val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n')
            val parts = normalized.split('\n')
            parts.forEachIndexed { idx, part ->
                if (idx > 0) flushLine()
                if (part.isNotEmpty()) {
                    if (lineStartMs < 0L) lineStartMs = tsMs
                    wordRuns += tsMs to part
                }
            }
            if (normalized.endsWith("\n")) {
                flushLine()
            }
        }
        flushLine()
        return lines.joinToString("\n").takeIf { it.isNotBlank() }
    }

    private fun formatLrcTimestamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val minutes = clamped / 60_000
        val seconds = (clamped % 60_000) / 1_000
        val millis = clamped % 1_000
        return String.format(Locale.ROOT, "[%02d:%02d.%03d]", minutes, seconds, millis)
    }

    private fun formatEnhancedTimestamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val minutes = clamped / 60_000
        val seconds = (clamped % 60_000) / 1_000
        val millis = clamped % 1_000
        return String.format(Locale.ROOT, "<%02d:%02d.%03d>", minutes, seconds, millis)
    }

    /** encoding, three-letter language, a terminated description, then the lyrics. */
    private fun usltText(bytes: ByteArray, from: Int, until: Int): String? {
        if (until - from < 5) return null
        val charset = when (bytes[from].toInt()) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> return null
        }
        val wide = charset == Charsets.UTF_16 || charset == Charsets.UTF_16BE
        var at = from + 4
        // Skip the description up to and past its terminator.
        while (at < until) {
            if (!wide && bytes[at] == 0.toByte()) { at += 1; break }
            if (wide && at + 1 < until && bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) { at += 2; break }
            at += if (wide) 2 else 1
        }
        if (at >= until) return null
        return String(bytes, at, until - at, charset).trimEnd('\u0000').takeIf { it.isNotBlank() }
    }

    private fun syncsafe(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7F) shl 21) or ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or (b[off + 3].toInt() and 0x7F)

    private fun deUnsync(b: ByteArray, from: Int, until: Int): ByteArray {
        val out = ByteArrayOutputStream(until - from)
        var i = from
        while (i < until) {
            out.write(b[i].toInt())
            i += if (b[i] == 0xFF.toByte() && i + 1 < until && b[i + 1] == 0.toByte()) 2 else 1
        }
        return out.toByteArray()
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean {
        if (size < prefix.size) return false
        return prefix.indices.all { this[it] == prefix[it] }
    }

    /** `ftyp` at offset 4 is what says "this is an MP4" — there is no leading magic. */
    private fun ByteArray.isMp4(): Boolean =
        size > 12 && this[4] == 'f'.code.toByte() && this[5] == 't'.code.toByte() &&
            this[6] == 'y'.code.toByte() && this[7] == 'p'.code.toByte()

    private fun ByteArray.indexOf(needle: ByteArray, from: Int, until: Int): Int? {
        if (needle.isEmpty()) return null
        val last = minOf(until, size) - needle.size
        var i = from.coerceAtLeast(0)
        outer@ while (i <= last) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) {
                    i++
                    continue@outer
                }
            }
            return i
        }
        return null
    }

    private fun readU32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF) shl 24) or ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or (b[off + 3].toLong() and 0xFF)

    private fun readU64(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        return v
    }

    private const val FLAC_VORBIS_COMMENT = 4
    private const val MATROSKA_TAIL_BYTES = 1024 * 1024
    private val ISRC_PATTERN = Regex("""^[A-Z]{2}[A-Z0-9]{3}\d{7}$""")
    private val FREEFORM_ATOM = "----".toByteArray(Charsets.ISO_8859_1)
    private val FLAC_MAGIC = "fLaC".toByteArray(Charsets.US_ASCII)
    private val ID3_MAGIC = "ID3".toByteArray(Charsets.US_ASCII)
    private val LRC_ID_TAG = Regex("""\[[A-Za-z#]+:[^\]]*]""")
    private val LRC_OFFSET_TAG = Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val MATROSKA_MAGIC = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    private val DATA_ATOM = "data".toByteArray(Charsets.ISO_8859_1)
    private val LYR_ATOM = byteArrayOf(0xA9.toByte()) + "lyr".toByteArray(Charsets.ISO_8859_1)
    private val ID_SIMPLETAG = byteArrayOf(0x67, 0xC8.toByte())
    private val ID_TAGNAME = byteArrayOf(0x45, 0xA3.toByte())
    private val ID_TAGSTRING = byteArrayOf(0x44, 0x87.toByte())
}
