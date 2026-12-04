package dev.heyshaquib.melodrift.data

import dev.heyshaquib.melodrift.data.model.ArtistRef
import dev.heyshaquib.melodrift.data.model.HomeShelf
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.TopPick
import dev.heyshaquib.melodrift.data.model.TopPickKind
import dev.heyshaquib.melodrift.data.model.TopPickMood
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDateTime
import java.util.Locale

/**
 * Local-only Top Picks storage and mood station stubs.
 *
 * Online InnerTube/Apple artist fetches were removed in Phase 3; local
 * Top Picks shelves are reconstructed cleanly around local library metadata in
 * Phase 4/5.
 */
object TopPicks {

    data class LocalTaste(
        val artists: List<ArtistRef> = emptyList(),
        val songs: List<Song> = emptyList(),
        val genres: List<String> = emptyList(),
    )

    @Suppress("UNUSED_PARAMETER")
    suspend fun build(
        homeShelves: List<HomeShelf>,
        local: LocalTaste,
        now: LocalDateTime = LocalDateTime.now(),
    ): List<TopPick> = emptyList()

    suspend fun queue(pick: TopPick): Result<List<Song>> =
        Result.failure(IllegalStateException("Online mixes unavailable in offline mode (${pick.kind})"))

    fun moodStation(mood: TopPickMood, hints: List<String> = regionHints()): TopPick =
        TopPick(kind = TopPickKind.MOOD, mood = mood, hints = hints)

    fun regionHints(): List<String> = when (Locale.getDefault().country) {
        "IN" -> listOf("bollywood", "indian", "hindi", "punjabi", "desi")
        "PK" -> listOf("pakistani", "urdu", "punjabi")
        "KR" -> listOf("k-pop", "korean")
        "JP" -> listOf("j-pop", "japanese")
        "BR" -> listOf("brazil", "sertanejo", "funk")
        "MX", "ES", "AR", "CO", "CL", "PE" -> listOf("latin", "latino", "reggaeton")
        else -> emptyList()
    }

    @Serializable
    data class Stored(
        val listener: String?,
        val day: String,
        val picks: List<TopPick>,
        val photos: Map<String, String> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(stored: Stored): String = json.encodeToString(Stored.serializer(), stored)

    fun decode(text: String): Stored? = runCatching { json.decodeFromString(Stored.serializer(), text) }.getOrNull()
}
