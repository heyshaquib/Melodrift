package dev.heyshaquib.melodrift.data.lyrics

import android.content.Context
import dev.heyshaquib.melodrift.data.settings.AppSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Bounded gzipped disk + memory LRU cache for online-fetched lyrics under [Context.getCacheDir].
 *
 * Online lyrics are never written into [TrackLyricsEntity.importedRaw] so SAF exports and
 * user-imported `.lrc`/`.ttml` indicators stay strictly separate, while previously fetched
 * lyrics still render offline and preserve their true originating [LyricsSource].
 */
object OnlineLyricsCache {

    private const val CACHE_DIR_NAME = "online_lyrics_v1"
    private const val CACHE_VERSION = 1
    private const val MAX_CACHE_BYTES = 20L * 1024L * 1024L
    private const val MEMORY_LIMIT = 48

    private val diskLock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    private val memory: MutableMap<String, LyricsRepository.Result> = Collections.synchronizedMap(
        object : LinkedHashMap<String, LyricsRepository.Result>(MEMORY_LIMIT, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, LyricsRepository.Result>) =
                size > MEMORY_LIMIT
        },
    )

    private val onlineSources: List<LyricsSource> = LyricsSource.entries.filter {
        !it.hidden && it != LyricsSource.EMBEDDED && it != LyricsSource.LOCAL_FILE
    }

    fun isPlaceholderMetadata(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.isEmpty() ||
            trimmed.equals("Unknown Artist", ignoreCase = true) ||
            trimmed.equals("<unknown>", ignoreCase = true) ||
            trimmed.equals("Unknown", ignoreCase = true)
    }

    fun canLookup(title: String, artist: String): Boolean =
        !isPlaceholderMetadata(title) && !isPlaceholderMetadata(artist)

    fun isOnlineSource(source: LyricsSource): Boolean =
        source != LyricsSource.EMBEDDED && source != LyricsSource.LOCAL_FILE

    fun put(
        context: Context,
        title: String,
        artist: String,
        durationMs: Long,
        result: LyricsRepository.Result,
    ) {
        if (!isOnlineSource(result.source)) return
        if (result.lines.none { it.text.isNotBlank() }) return
        if (!canLookup(title, artist)) return

        val key = entryKey(title, artist, durationMs, result.source)
        memory[key] = result

        val dir = cacheDir(context)
        val payload = CachedPayload(
            version = CACHE_VERSION,
            source = result.source.name,
            lines = result.lines.map(CachedLine::from),
        )
        synchronized(diskLock) {
            if (!dir.exists() && !dir.mkdirs()) return
            val dest = File(dir, "$key.json.gz")
            val tmp = File(dir, "$key.tmp")
            runCatching {
                GZIPOutputStream(FileOutputStream(tmp)).bufferedWriter().use { writer ->
                    writer.write(json.encodeToString(payload))
                }
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                trimCacheLocked(dir)
            }.onFailure {
                tmp.delete()
            }
        }
    }

    fun cachedResults(
        context: Context,
        title: String,
        artist: String,
        durationMs: Long,
        allowed: Set<LyricsSource>,
    ): Map<LyricsSource, LyricsRepository.Result> {
        if (!canLookup(title, artist)) return emptyMap()
        val out = LinkedHashMap<LyricsSource, LyricsRepository.Result>()
        for (source in onlineSources) {
            if (source !in allowed) continue
            get(context, title, artist, durationMs, source)?.let { out[source] = it }
        }
        return out
    }

    fun get(
        context: Context,
        title: String,
        artist: String,
        durationMs: Long,
        source: LyricsSource,
    ): LyricsRepository.Result? {
        if (!isOnlineSource(source) || !canLookup(title, artist)) return null
        val key = entryKey(title, artist, durationMs, source)
        memory[key]?.let { return it }

        val file = File(cacheDir(context), "$key.json.gz")
        val loaded = synchronized(diskLock) {
            if (!file.isFile) return@synchronized null
            runCatching {
                val payload = GZIPInputStream(FileInputStream(file)).bufferedReader().use {
                    json.decodeFromString<CachedPayload>(it.readText())
                }
                if (payload.version != CACHE_VERSION || payload.source != source.name) return@runCatching null
                val lines = payload.lines.map(CachedLine::toModel).takeIf { found ->
                    found.any { it.text.isNotBlank() }
                } ?: return@runCatching null
                file.setLastModified(System.currentTimeMillis())
                LyricsRepository.Result(source, lines)
            }.getOrNull()
        }
        if (loaded != null) {
            memory[key] = loaded
        }
        return loaded
    }

    fun best(
        context: Context,
        title: String,
        artist: String,
        durationMs: Long,
        allowed: Set<LyricsSource> = AppSettings.lyricsSources.value,
        order: List<LyricsSource> = AppSettings.lyricsSourceOrder.value,
        prioritizeSyllableSync: Boolean = AppSettings.prioritizeSyllableSync.value,
    ): LyricsRepository.Result? {
        if (!canLookup(title, artist)) return null
        val ordered = (order + LyricsSource.offered)
            .distinct()
            .filter { it in allowed && isOnlineSource(it) && !it.hidden }
        var lineSynced: LyricsRepository.Result? = null
        var plain: LyricsRepository.Result? = null
        for (source in ordered) {
            val found = get(context, title, artist, durationMs, source) ?: continue
            if (found.lines.any { it.isWordSynced }) return found
            if (found.lines.any { it.timeMs > 0L }) {
                if (!prioritizeSyllableSync) return found
                if (lineSynced == null) lineSynced = found
            } else if (plain == null) {
                plain = found
            }
        }
        return lineSynced ?: plain
    }

    fun clear(context: Context) {
        memory.clear()
        val dir = cacheDir(context)
        synchronized(diskLock) {
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, CACHE_DIR_NAME)

    private fun entryKey(
        title: String,
        artist: String,
        durationMs: Long,
        source: LyricsSource,
    ): String {
        val raw = buildString {
            append(title.forLyricsSearch().lowercase(Locale.ROOT)).append('\u0000')
            append(artist.artistForLyricsSearch().lowercase(Locale.ROOT)).append('\u0000')
            append((durationMs / 1000L).coerceAtLeast(0L)).append('\u0000')
            append(source.name)
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun trimCacheLocked(directory: File) {
        val files = directory.listFiles { file -> file.name.endsWith(".json.gz") }
            ?.sortedByDescending(File::lastModified)
            .orEmpty()
        var kept = 0L
        files.forEach { file ->
            kept += file.length()
            if (kept > MAX_CACHE_BYTES) file.delete()
        }
    }

    @Serializable
    private data class CachedPayload(
        val version: Int = CACHE_VERSION,
        val source: String,
        val lines: List<CachedLine>,
    )

    @Serializable
    private data class CachedLine(
        val timeMs: Long,
        val text: String,
        val words: List<CachedWord> = emptyList(),
        val sungUntilMs: Long? = null,
        val background: CachedLine? = null,
        val alignmentEnd: Boolean = false,
    ) {
        fun toModel(): LyricLine = LyricLine(
            timeMs = timeMs,
            text = text,
            words = words.map(CachedWord::toModel),
            sungUntilMs = sungUntilMs,
            background = background?.toModel(),
            alignment = if (alignmentEnd) LyricAlignment.End else LyricAlignment.Start,
        )

        companion object {
            fun from(line: LyricLine): CachedLine = CachedLine(
                timeMs = line.timeMs,
                text = line.text,
                words = line.words.map(CachedWord::from),
                sungUntilMs = line.sungUntilMs,
                background = line.background?.let(::from),
                alignmentEnd = line.alignment == LyricAlignment.End,
            )
        }
    }

    @Serializable
    private data class CachedWord(
        val startMs: Long,
        val endMs: Long,
        val text: String,
        val syllables: List<CachedSyllable> = emptyList(),
    ) {
        fun toModel(): LyricWord = LyricWord(
            startMs = startMs,
            endMs = endMs,
            text = text,
            syllables = syllables.map(CachedSyllable::toModel),
        )

        companion object {
            fun from(word: LyricWord): CachedWord = CachedWord(
                startMs = word.startMs,
                endMs = word.endMs,
                text = word.text,
                syllables = word.syllables.map(CachedSyllable::from),
            )
        }
    }

    @Serializable
    private data class CachedSyllable(
        val startMs: Long,
        val endMs: Long,
        val startChar: Int,
        val endChar: Int,
    ) {
        fun toModel(): LyricSyllable = LyricSyllable(startMs, endMs, startChar, endChar)

        companion object {
            fun from(syllable: LyricSyllable): CachedSyllable =
                CachedSyllable(syllable.startMs, syllable.endMs, syllable.startChar, syllable.endChar)
        }
    }
}
