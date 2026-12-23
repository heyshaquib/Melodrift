package dev.heyshaquib.melodrift.playback

import android.content.Context
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.core.net.toUri
import dev.heyshaquib.melodrift.data.DebugLog as Log
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.TrackAnalysisEntity
import dev.heyshaquib.melodrift.playback.smart.AudioDecoder
import dev.heyshaquib.melodrift.playback.smart.LocalAudioSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Resolves ReplayGain / EBU R128 / iTunNORM loudness metadata and runs an
 * on-device ITU-R BS.1770-4 loudness scan when embedded tags are absent.
 *
 * Results are cached lock-free in memory for audio-thread reads by
 * [LoudnessProcessor] and persisted in Room ([LocalIndexStore]) so each track
 * is analyzed once.
 */
object LocalLoudnessResolver {

    private const val TAG = "MelodriftLoudness"
    private const val MAX_TAG_BYTES = 2 * 1024 * 1024
    private const val MAX_R128_SCAN_SECONDS = 600.0
    private const val MIN_GAIN_MB = -1800
    private const val MAX_GAIN_MB = 1200

    data class LoudnessResult(
        val gainDb: Float,
        val gainMb: Int,
        val lufs: Float,
    )

    data class ScanProgress(
        val scanning: Boolean = false,
        val completed: Int = 0,
        val total: Int = 0,
        val updated: Int = 0,
    )

    private val _scanProgress = MutableStateFlow(ScanProgress())
    val scanProgress: StateFlow<ScanProgress> = _scanProgress.asStateFlow()

    private val cache = ConcurrentHashMap<String, LoudnessResult>()
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, "melodrift-loudness").apply { isDaemon = true }
    }

    /** Audio-thread-safe gain lookup in millibels (mB). */
    fun gainMb(mediaId: String?): Int? {
        if (mediaId.isNullOrBlank()) return null
        return cache[mediaId]?.gainMb ?: warmFromIndex(mediaId)?.gainMb
    }

    fun loudnessInfo(mediaId: String?): LoudnessResult? {
        if (mediaId.isNullOrBlank()) return null
        return cache[mediaId] ?: warmFromIndex(mediaId)
    }

    fun warmFromIndex(mediaId: String): LoudnessResult? {
        val analysis = LocalIndexStore.analysis(mediaId) ?: return null
        val gainDb = analysis.recommendedGainDb ?: return null
        val lufs = analysis.measuredLufs
            ?: analysis.r128TrackGainDb?.let { EbuR128Loudness.R128_REFERENCE_LUFS - it }
            ?: analysis.replayGainTrackDb?.let { EbuR128Loudness.REPLAY_GAIN_REFERENCE_LUFS - it }
            ?: analysis.replayGainAlbumDb?.let { EbuR128Loudness.REPLAY_GAIN_REFERENCE_LUFS - it }
            ?: analysis.iTunNormDb?.let { EbuR128Loudness.ITUNES_SOUNDCHECK_REFERENCE_LUFS - it }
            ?: (EbuR128Loudness.DEFAULT_TARGET_LUFS - gainDb)
        val result = LoudnessResult(
            gainDb = gainDb,
            gainMb = (gainDb * 100f).roundToInt().coerceIn(MIN_GAIN_MB, MAX_GAIN_MB),
            lufs = lufs,
        )
        cache[mediaId] = result
        return result
    }

    fun ensureResolved(
        context: Context,
        mediaId: String?,
        nextMediaId: String?,
        onResolved: (String) -> Unit,
    ) {
        val targets = listOfNotNull(mediaId, nextMediaId).filter { it.isNotBlank() }.distinct()
        targets.forEach { target ->
            if (cache.containsKey(target)) return@forEach
            warmFromIndex(target)?.let {
                onResolved(target)
                return@forEach
            }
            if (!inFlight.add(target)) return@forEach
            val app = context.applicationContext
            executor.execute {
                try {
                    val resolved = resolveTrack(app, target)
                    if (resolved != null) {
                        cache[target] = resolved
                        onResolved(target)
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Loudness scan failed for $target: ${t.message}")
                } finally {
                    inFlight.remove(target)
                }
            }
        }
    }

    /**
     * Scans all indexed local tracks without cached loudness data (tags or ITU-R BS.1770-4)
     * in sequence on a background worker and publishes progress via [scanProgress].
     */
    fun scanLibraryAsync(context: Context) {
        if (_scanProgress.value.scanning) return
        val app = context.applicationContext
        val targets = LocalIndexStore.indexedTracks()
        if (targets.isEmpty()) {
            _scanProgress.value = ScanProgress(scanning = false, completed = 0, total = 0, updated = 0)
            return
        }
        _scanProgress.value = ScanProgress(scanning = true, completed = 0, total = targets.size, updated = 0)
        executor.execute {
            var completed = 0
            var updated = 0
            try {
                targets.forEach { track ->
                    val uriKey = track.localUri
                    val before = LocalIndexStore.analysis(uriKey)?.recommendedGainDb
                    val res = runCatching { resolveTrack(app, uriKey) }.getOrNull()
                    if (res != null) {
                        cache[uriKey] = res
                        if (before == null) updated++
                    }
                    completed++
                    _scanProgress.value = ScanProgress(
                        scanning = true,
                        completed = completed,
                        total = targets.size,
                        updated = updated,
                    )
                }
            } finally {
                _scanProgress.value = ScanProgress(
                    scanning = false,
                    completed = completed,
                    total = targets.size,
                    updated = updated,
                )
            }
        }
    }

    internal fun resolveTrack(context: Context, uriString: String): LoudnessResult? {
        val uri = uriString.toUri()
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") return null

        val trackRow = LocalIndexStore.track(uriString)
        val existingAnalysis = LocalIndexStore.analysis(uriString)
        if (existingAnalysis?.recommendedGainDb != null &&
            existingAnalysis.scannedModifiedSeconds == trackRow?.dateModifiedSeconds
        ) {
            return warmFromIndex(uriString)
        }

        val tagInfo = readEmbeddedTags(context, uri)
        val techInfo = readTechnicalFormat(context, uri, trackRow?.localPath)

        val tagGainDb = tagInfo?.recommendedGainDb
        val tagLufs = tagInfo?.estimatedLufs
        if (tagInfo != null && tagGainDb != null && tagLufs != null) {
            LocalIndexStore.mergeAnalysis(
                TrackAnalysisEntity(
                    trackKey = uriString,
                    replayGainTrackDb = tagInfo.replayGainTrackDb,
                    replayGainAlbumDb = tagInfo.replayGainAlbumDb,
                    replayGainPeak = tagInfo.replayGainPeak,
                    r128TrackGainDb = tagInfo.r128TrackGainDb,
                    iTunNormDb = tagInfo.iTunNormDb,
                    measuredLufs = tagLufs,
                    measuredPeakLinear = tagInfo.replayGainPeak,
                    recommendedGainDb = tagGainDb,
                    bpm = tagInfo.bpm,
                    musicalKey = tagInfo.musicalKey,
                    genreTag = tagInfo.genre,
                    bitrateBps = techInfo.bitrateBps,
                    sampleRateHz = techInfo.sampleRateHz,
                    channelCount = techInfo.channelCount,
                    codecName = techInfo.codecName,
                    bitDepth = techInfo.bitDepth,
                    scannedModifiedSeconds = trackRow?.dateModifiedSeconds,
                    scannedAtMs = System.currentTimeMillis(),
                ),
            )
            return LoudnessResult(
                gainDb = tagGainDb,
                gainMb = (tagGainDb * 100f).roundToInt().coerceIn(MIN_GAIN_MB, MAX_GAIN_MB),
                lufs = tagLufs,
            )
        }

        // Persist genre, BPM/key, and technical format immediately even before R128 scan completes.
        if (tagInfo?.genre != null ||
            tagInfo?.bpm != null ||
            tagInfo?.musicalKey != null ||
            techInfo.sampleRateHz != null ||
            techInfo.codecName != null
        ) {
            LocalIndexStore.mergeAnalysis(
                TrackAnalysisEntity(
                    trackKey = uriString,
                    bpm = tagInfo?.bpm,
                    musicalKey = tagInfo?.musicalKey,
                    genreTag = tagInfo?.genre,
                    bitrateBps = techInfo.bitrateBps,
                    sampleRateHz = techInfo.sampleRateHz,
                    channelCount = techInfo.channelCount,
                    codecName = techInfo.codecName,
                    bitDepth = techInfo.bitDepth,
                    scannedModifiedSeconds = trackRow?.dateModifiedSeconds,
                    scannedAtMs = System.currentTimeMillis(),
                ),
            )
        }

        val measured = measureEbuR128(context, uri, trackRow?.durationMs) ?: return null
        LocalIndexStore.mergeAnalysis(
            TrackAnalysisEntity(
                trackKey = uriString,
                measuredLufs = measured.integratedLufs,
                measuredPeakLinear = measured.peakLinear,
                recommendedGainDb = measured.recommendedGainDb,
                bpm = tagInfo?.bpm,
                musicalKey = tagInfo?.musicalKey,
                genreTag = tagInfo?.genre,
                bitrateBps = techInfo.bitrateBps,
                sampleRateHz = techInfo.sampleRateHz,
                channelCount = techInfo.channelCount,
                codecName = techInfo.codecName,
                bitDepth = techInfo.bitDepth,
                scannedModifiedSeconds = trackRow?.dateModifiedSeconds,
                scannedAtMs = System.currentTimeMillis(),
            ),
        )
        return LoudnessResult(
            gainDb = measured.recommendedGainDb,
            gainMb = (measured.recommendedGainDb * 100f).roundToInt().coerceIn(MIN_GAIN_MB, MAX_GAIN_MB),
            lufs = measured.integratedLufs,
        )
    }

    private fun measureEbuR128(
        context: Context,
        uri: Uri,
        durationHintMs: Long?,
    ): EbuR128Loudness.Measurement? {
        // MediaExtractor.release() closes the MediaDataSource passed to setDataSource(), so never
        // reuse the duration probe's MediaDataSource for the full PCM decode pass.
        val hintedSeconds = durationHintMs?.takeIf { it > 0L }?.div(1000.0)
        val containerSeconds = hintedSeconds ?: openRandomAccess(context, uri)?.use { probeSource ->
            AudioDecoder.containerDurationSeconds(probeSource)
        }
        val duration = containerSeconds?.coerceAtMost(MAX_R128_SCAN_SECONDS) ?: MAX_R128_SCAN_SECONDS
        val streamSource = openRandomAccess(context, uri) ?: return null
        return streamSource.use { source ->
            try {
                var scanner: EbuR128Loudness? = null
                AudioDecoder.streamRegion(
                    source = source,
                    startSeconds = 0.0,
                    endSeconds = duration.coerceAtLeast(1.0),
                ) { samples, _, sampleRate ->
                    val estimator = scanner ?: EbuR128Loudness(sampleRateHz = sampleRate, channelCount = 1).also {
                        scanner = it
                    }
                    estimator.processMono(samples)
                }
                scanner?.measure()
            } catch (t: Throwable) {
                Log.d(TAG, "R128 scan skipped for $uri: ${t.message}")
                null
            }
        }
    }

    private fun openRandomAccess(context: Context, uri: Uri): MediaDataSource? {
        LocalAudioSource.open(context.contentResolver, uri)?.let { return it }
        val file = uri.path?.takeIf { uri.scheme == "file" }?.let(::File)?.takeIf(File::isFile) ?: return null
        val pfd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        val size = pfd.statSize
        if (size <= 0L) {
            runCatching { pfd.close() }
            return null
        }
        return object : MediaDataSource() {
            override fun getSize(): Long = size
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, sizeRead: Int): Int {
                if (position < 0 || position >= size) return -1
                if (sizeRead <= 0) return 0
                val wanted = minOf(sizeRead.toLong(), size - position).toInt()
                val n = android.system.Os.pread(pfd.fileDescriptor, buffer, offset, wanted, position)
                return if (n > 0) n else -1
            }
            override fun close() {
                runCatching { pfd.close() }
            }
        }
    }

    private fun readEmbeddedTags(context: Context, uri: Uri): ReplayGainTagReader.TagInfo? {
        // First try header-bounded read; if MP4/M4A puts moov after mdat, seek directly to moov.
        val head = runCatching {
            val stream = if (uri.scheme == "file") {
                uri.path?.let(::File)?.takeIf(File::exists)?.inputStream()
            } else {
                context.contentResolver.openInputStream(uri)
            }
            stream?.use { input ->
                val out = ByteArrayOutputStream(65_536)
                val buf = ByteArray(16_384)
                var total = 0
                while (total < MAX_TAG_BYTES) {
                    val read = input.read(buf, 0, minOf(buf.size, MAX_TAG_BYTES - total))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
                out.toByteArray()
            }
        }.getOrNull()

        if (head != null) {
            ReplayGainTagReader.fromBytes(head)?.let { return it }
            if (isMp4Header(head)) {
                readMp4MoovBytes(context, uri)?.let { moovBytes ->
                    ReplayGainTagReader.fromBytes(moovBytes)?.let { return it }
                }
            }
        }
        return null
    }

    private fun isMp4Header(bytes: ByteArray): Boolean =
        bytes.size > 12 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()

    private fun readMp4MoovBytes(context: Context, uri: Uri): ByteArray? {
        val source = openRandomAccess(context, uri) ?: return null
        return try {
            val length = source.size
            val ftyp = ByteArray(12)
            if (source.readAt(0L, ftyp, 0, 12) < 12) return null
            var pos = 0L
            val hdr = ByteArray(16)
            while (pos + 8 <= length) {
                val n = source.readAt(pos, hdr, 0, 16)
                if (n < 8) break
                val declared = ((hdr[0].toLong() and 0xFF) shl 24) or
                    ((hdr[1].toLong() and 0xFF) shl 16) or
                    ((hdr[2].toLong() and 0xFF) shl 8) or
                    (hdr[3].toLong() and 0xFF)
                val size = when (declared) {
                    1L -> {
                        if (n < 16) break
                        var s = 0L
                        for (i in 0 until 8) s = (s shl 8) or (hdr[8 + i].toLong() and 0xFF)
                        s
                    }
                    0L -> length - pos
                    else -> declared
                }
                if (size < 8L) break
                val type = String(hdr, 4, 4, Charsets.ISO_8859_1)
                if (type == "moov" && size <= MAX_TAG_BYTES) {
                    val moov = ByteArray(size.toInt())
                    var copied = 0
                    while (copied < moov.size) {
                        val read = source.readAt(pos + copied, moov, copied, moov.size - copied)
                        if (read <= 0) break
                        copied += read
                    }
                    // Prepend synthetic 8-byte ftyp signature so ReplayGainTagReader.mp4() recognizes MP4.
                    val fakeFtyp = byteArrayOf(0, 0, 0, 12, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 0, 0, 0, 0)
                    return fakeFtyp + moov
                }
                pos += size
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { source.close() }
        }
    }

    internal data class TechFormat(
        val sampleRateHz: Int? = null,
        val channelCount: Int? = null,
        val bitrateBps: Int? = null,
        val codecName: String? = null,
        val bitDepth: Int? = null,
    )

    internal fun readTechnicalFormat(context: Context, uri: Uri, localPath: String?): TechFormat {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            val audioFmt = (0 until extractor.trackCount)
                .map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return TechFormat(codecName = extensionCodec(localPath))
            val mime = audioFmt.getString(MediaFormat.KEY_MIME)
            val rate = if (audioFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) audioFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else null
            val ch = if (audioFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) audioFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else null
            val bitrate = if (audioFmt.containsKey(MediaFormat.KEY_BIT_RATE)) audioFmt.getInteger(MediaFormat.KEY_BIT_RATE) else null
            val bitDepth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                audioFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
            ) {
                when (audioFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                    android.media.AudioFormat.ENCODING_PCM_8BIT -> 8
                    android.media.AudioFormat.ENCODING_PCM_16BIT -> 16
                    android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                    android.media.AudioFormat.ENCODING_PCM_32BIT,
                    android.media.AudioFormat.ENCODING_PCM_FLOAT,
                    -> 32
                    else -> null
                }
            } else {
                null
            }
            TechFormat(
                sampleRateHz = rate,
                channelCount = ch,
                bitrateBps = bitrate?.takeIf { it > 0 },
                codecName = friendlyCodec(mime, localPath),
                bitDepth = bitDepth,
            )
        } catch (_: Throwable) {
            TechFormat(codecName = extensionCodec(localPath))
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun extensionCodec(path: String?): String? =
        path?.substringAfterLast('.', "")?.uppercase()?.takeIf { it.isNotEmpty() && it.length <= 5 }

    private fun friendlyCodec(mime: String?, path: String?): String? = when (mime?.lowercase()) {
        MediaFormat.MIMETYPE_AUDIO_MPEG -> "MP3"
        MediaFormat.MIMETYPE_AUDIO_FLAC -> "FLAC"
        MediaFormat.MIMETYPE_AUDIO_OPUS -> "Opus"
        MediaFormat.MIMETYPE_AUDIO_VORBIS -> "Vorbis"
        MediaFormat.MIMETYPE_AUDIO_AAC -> if (path?.endsWith(".m4a", true) == true) "AAC (M4A)" else "AAC"
        MediaFormat.MIMETYPE_AUDIO_RAW -> "PCM"
        "audio/alac" -> "ALAC"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        "audio/eac3-joc" -> "Dolby Atmos"
        "audio/ac4" -> "AC-4"
        else -> extensionCodec(path) ?: mime?.substringAfter('/')?.uppercase()
    }
}
