package dev.heyshaquib.melodrift.ui.replay.year

import android.content.Context
import android.util.Log
import dev.heyshaquib.melodrift.data.lyrics.EmbeddedLyrics
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.durationMillis
import dev.heyshaquib.melodrift.data.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Songs' best parts ([BestPart]) for the Replay year story, resolved locally
 * from embedded synced lyrics or track duration fallback.
 */
object BestParts {

    /** Starts already worked out this run, so reopening the story doesn't parse twice. */
    private val starts = ConcurrentHashMap<String, BestPartStart>()

    /** What is already known about [videoId], without parsing anything. */
    fun known(videoId: String): BestPartStart? = starts[videoId]

    /** Where [song]'s best part starts, from embedded synced lyrics or fallback. */
    suspend fun startFor(context: Context, song: Song): BestPartStart {
        starts[song.videoId]?.let { return it }
        val durationMs = song.durationText.durationMillis().takeIf { it > 0 } ?: 0L
        val lines = syncedLines(context, song).orEmpty()
        val result = BestPart.pick(heat = null, lines = lines, durationMs = durationMs)
        if (result.source != BestPartStart.Source.FALLBACK) starts[song.videoId] = result
        return result
    }

    private suspend fun syncedLines(context: Context, song: Song): List<LyricLine>? {
        if (!AppSettings.syncedLyrics.value) return null
        val uri = song.localUri ?: return null
        return withContext(Dispatchers.IO) {
            try {
                EmbeddedLyrics.forUri(context, uri)?.takeIf(EmbeddedLyrics::isSynced)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "no lyrics for ${song.videoId}: ${e.message}")
                null
            }
        }
    }

    private const val TAG = "MelodriftBestPart"
}
