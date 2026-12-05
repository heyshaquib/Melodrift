package dev.heyshaquib.melodrift.data.localdb

import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Computes stable metadata fingerprints and resolves moved or re-indexed local
 * tracks across MediaStore rescans without losing playlists, lyrics, offsets,
 * or analysis measurements.
 */
object MetadataFingerprint {

    private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val MULTI_SPACE = Regex("\\s+")
    private val ARTIST_SPLIT = Regex("""\s*,\s*|\s+&\s+|\s+＆\s+|\s+(?:feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)

    data class IndexedTrack(
        val trackKey: String,
        val localUri: String,
        val localPath: String?,
        val displayName: String?,
        val fileSizeBytes: Long?,
        val title: String,
        val artist: String,
        val albumName: String?,
        val durationMs: Long,
        val metadataHash: String,
    )

    data class StaleReference(
        val trackKey: String,
        val localPath: String?,
        val displayName: String?,
        val fileSizeBytes: Long?,
        val title: String,
        val artist: String,
        val albumName: String?,
        val durationMs: Long,
        val metadataHash: String?,
    )

    enum class MatchReason {
        EXACT_URI,
        PATH,
        FILENAME_AND_SIZE,
        METADATA_HASH,
        METADATA_FUZZY,
    }

    data class RelinkMatch(
        val target: IndexedTrack,
        val reason: MatchReason,
    )

    fun normalize(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    fun primaryArtistNormalized(artist: String): String =
        normalize(artist.split(ARTIST_SPLIT, limit = 2).firstOrNull() ?: artist)

    fun normalizePath(path: String?): String? =
        path?.replace('\\', '/')?.trimEnd('/')?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    /**
     * Rounds duration to 1-second buckets so slight container header variance
     * between MediaStore and extractors yields the same hash.
     */
    fun computeHash(
        title: String,
        artist: String,
        albumName: String?,
        durationMs: Long,
        fileSizeBytes: Long?,
    ): String {
        val durBucket = if (durationMs > 0) ((durationMs + 500L) / 1_000L) else 0L
        val payload = listOf(
            normalize(title),
            primaryArtistNormalized(artist),
            normalize(albumName),
            durBucket.toString(),
            (fileSizeBytes ?: -1L).toString(),
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    fun findRelinkTarget(
        stale: StaleReference,
        candidates: List<IndexedTrack>,
    ): RelinkMatch? {
        if (candidates.isEmpty()) return null

        candidates.firstOrNull { it.trackKey == stale.trackKey || it.localUri == stale.trackKey }
            ?.let { return RelinkMatch(it, MatchReason.EXACT_URI) }

        val stalePath = normalizePath(stale.localPath)
        if (stalePath != null) {
            candidates.firstOrNull { normalizePath(it.localPath) == stalePath }
                ?.let { return RelinkMatch(it, MatchReason.PATH) }
        }

        val staleName = stale.displayName?.trim()?.takeIf { it.isNotEmpty() }
        val staleSize = stale.fileSizeBytes?.takeIf { it > 0L }
        if (staleName != null && staleSize != null) {
            candidates.firstOrNull {
                it.fileSizeBytes == staleSize &&
                    it.displayName?.trim().equals(staleName, ignoreCase = true)
            }?.let { return RelinkMatch(it, MatchReason.FILENAME_AND_SIZE) }
        }

        val staleHash = stale.metadataHash?.takeIf { it.isNotBlank() }
        if (staleHash != null) {
            candidates.firstOrNull { it.metadataHash == staleHash }
                ?.let { return RelinkMatch(it, MatchReason.METADATA_HASH) }
        }

        val normTitle = normalize(stale.title)
        val normArtist = primaryArtistNormalized(stale.artist)
        if (normTitle.isNotEmpty() && normArtist.isNotEmpty()) {
            candidates.firstOrNull { candidate ->
                normalize(candidate.title) == normTitle &&
                    primaryArtistNormalized(candidate.artist) == normArtist &&
                    (stale.durationMs <= 0L || candidate.durationMs <= 0L ||
                        abs(candidate.durationMs - stale.durationMs) <= 2_000L)
            }?.let { return RelinkMatch(it, MatchReason.METADATA_FUZZY) }
        }

        return null
    }
}
