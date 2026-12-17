package dev.heyshaquib.melodrift.ui.replay.year

import android.content.Context
import android.util.Log
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.lyrics.EmbeddedLyrics
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.data.lyrics.OnlineLyricsCache
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.durationMillis
import dev.heyshaquib.melodrift.data.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Songs' best parts ([BestPart]) for the Replay year story, resolved from
 * embedded/sidecar synced lyrics or bounded cached online lyrics.
 */
object BestParts {

    private val starts = ConcurrentHashMap<String, BestPartStart>()

    @Volatile
    private var cachedRevision: Long = -1L

    fun known(videoId: String): BestPartStart? {
        if (cachedRevision != LocalIndexStore.lyricsRevision.value) return null
        return starts[videoId]
    }

    suspend fun startFor(context: Context, song: Song): BestPartStart {
        val revision = LocalIndexStore.lyricsRevision.value
        if (cachedRevision != revision) {
            starts.clear()
            cachedRevision = revision
        }
        starts[song.videoId]?.let { return it }
        val durationMs = song.durationText.durationMillis().takeIf { it > 0 } ?: 0L
        val lines = syncedLines(context, song, durationMs).orEmpty()
        val result = BestPart.pick(heat = null, lines = lines, durationMs = durationMs)
        if (result.source != BestPartStart.Source.FALLBACK) starts[song.videoId] = result
        return result
    }

    private suspend fun syncedLines(context: Context, song: Song, durationMs: Long): List<LyricLine>? {
        if (!AppSettings.syncedLyrics.value) return null
        val local = song.localUri?.let { uri ->
            withContext(Dispatchers.IO) {
                try {
                    EmbeddedLyrics.forUri(context, uri)?.takeIf(EmbeddedLyrics::isSynced)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "no local lyrics for ${song.videoId}: ${e.message}")
                    null
                }
            }
        }
        if (local != null) return local
        return withContext(Dispatchers.IO) {
            OnlineLyricsCache.best(
                context = context,
                title = song.title,
                artist = song.artist,
                durationMs = durationMs,
            )?.lines?.takeIf(EmbeddedLyrics::isSynced)
        }
    }

    private const val TAG = "MelodriftBestPart"
}
