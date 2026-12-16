package dev.heyshaquib.melodrift.ui.components

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.TrackAnalysisEntity
import dev.heyshaquib.melodrift.data.localdb.TrackEntity
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import dev.heyshaquib.melodrift.playback.LocalLoudnessResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/** Shows rich on-device metadata, audio format, loudness, tempo/key, size, and play stats. */
@Composable
internal fun SongInfoDialog(song: Song, onDismiss: () -> Unit) {
    val creditsScroll = rememberScrollState()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val context = LocalContext.current
    val trackKey = song.localUri ?: song.videoId
    val revision by LocalIndexStore.indexRevision.collectAsStateWithLifecycle()

    val indexedTrack = remember(trackKey, revision) { LocalIndexStore.track(trackKey) }
    val indexedAnalysis = remember(trackKey, revision) { LocalIndexStore.analysis(trackKey) }

    val statsSnapshot by produceState<Pair<Int, Long>?>(initialValue = null, trackKey, song.title, song.artist) {
        value = withContext(Dispatchers.IO) {
            if (trackKey.startsWith("content://") || trackKey.startsWith("file://")) {
                LocalLoudnessResolver.resolveTrack(context, trackKey)
            }
            val recent = ListeningStats.recentTrackStats(250)
            val matched = recent.firstOrNull {
                it.trackKey == trackKey ||
                    (it.title.equals(song.title, ignoreCase = true) && it.artist.equals(song.artist, ignoreCase = true))
            }
            if (matched != null) matched.plays to matched.ms else 0 to 0L
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .mornyeDialogCardEntrance(overlayKey = "song_info_dialog")
                .width(ALERT_WIDTH)
                .clip(RoundedCornerShape(ALERT_CORNER))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 19.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.song_info),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                    color = onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = song.title,
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (song.artist.isNotBlank()) {
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                        color = onSurface.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            AlertRule()
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(creditsScroll),
            ) {
                SongInfoRows(
                    song = song,
                    track = indexedTrack,
                    analysis = indexedAnalysis,
                    stats = statsSnapshot,
                    fileSizeFormatted = indexedTrack?.fileSizeBytes?.takeIf { it > 0L }?.let {
                        Formatter.formatShortFileSize(context, it)
                    },
                )
            }
            AlertRule()
            AlertAction(label = stringResource(R.string.done), emphasised = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun SongInfoRows(
    song: Song,
    track: TrackEntity?,
    analysis: TrackAnalysisEntity?,
    stats: Pair<Int, Long>?,
    fileSizeFormatted: String?,
) {
    val unavailable = stringResource(R.string.song_info_unavailable)
    SongInfoRow(
        label = stringResource(R.string.song_info_album),
        value = song.albumName?.takeIf { it.isNotBlank() }
            ?: track?.albumName?.takeIf { it.isNotBlank() }
            ?: unavailable,
    )

    val genre = track?.genre?.takeIf { it.isNotBlank() }
        ?: analysis?.genreTag?.takeIf { it.isNotBlank() }
    if (genre != null) {
        SongInfoRow(
            label = stringResource(R.string.song_info_genre),
            value = genre,
        )
    }

    track?.year?.takeIf { it > 0 }?.let { year ->
        SongInfoRow(
            label = stringResource(R.string.song_info_year),
            value = year.toString(),
        )
    }

    formatSummary(track, analysis)?.let { formatText ->
        SongInfoRow(
            label = stringResource(R.string.song_info_format),
            value = formatText,
        )
    }

    loudnessSummary(analysis)?.let { loudnessText ->
        SongInfoRow(
            label = stringResource(R.string.song_info_loudness),
            value = loudnessText,
        )
    }

    tempoKeySummary(analysis)?.let { tempoKey ->
        SongInfoRow(
            label = stringResource(R.string.song_info_tempo_key),
            value = tempoKey,
        )
    }

    if (fileSizeFormatted != null) {
        SongInfoRow(
            label = stringResource(R.string.song_info_file_size),
            value = fileSizeFormatted,
        )
    }

    if (stats != null && (stats.first > 0 || stats.second >= 60_000L)) {
        val (plays, ms) = stats
        val mins = (ms / 60_000L).toInt()
        val label = if (mins > 0) "$plays · $mins min" else plays.toString()
        SongInfoRow(
            label = stringResource(R.string.song_info_plays),
            value = label,
        )
    }
}

private fun formatSummary(track: TrackEntity?, analysis: TrackAnalysisEntity?): String? {
    val codec = analysis?.codecName?.takeIf { it.isNotBlank() }
        ?: track?.mimeType?.substringAfter('/')?.uppercase(Locale.ROOT)
    val bitDepth = analysis?.bitDepth?.takeIf { it > 0 }?.let { "$it-bit" }
    val sampleRate = (analysis?.sampleRateHz ?: track?.sampleRateHz)?.takeIf { it > 0 }?.let { hz ->
        if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(Locale.US, "%.1f kHz", hz / 1000.0)
    }
    val bitrate = (analysis?.bitrateBps ?: track?.bitrateBps)?.takeIf { it > 0 }?.let { bps ->
        "${(bps / 1000.0).roundToInt()} kbps"
    }
    val parts = listOfNotNull(codec, bitDepth, sampleRate, bitrate)
    return if (parts.isEmpty()) null else parts.joinToString(" · ")
}

private fun loudnessSummary(analysis: TrackAnalysisEntity?): String? {
    analysis ?: return null
    val gain = analysis.recommendedGainDb?.let { String.format(Locale.US, "%+.1f dB", it) }
    val lufs = analysis.measuredLufs?.let { String.format(Locale.US, "%.1f LUFS", it) }
    return listOfNotNull(gain, lufs).takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun tempoKeySummary(analysis: TrackAnalysisEntity?): String? {
    analysis ?: return null
    val bpm = analysis.bpm?.takeIf { it > 0.0 }?.let { "${it.roundToInt()} BPM" }
    val key = analysis.musicalKey?.takeIf { it.isNotBlank() }
    return listOfNotNull(bpm, key).takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** Label on the left, value on the right; a small spinner stands in for the value while it loads. */
@Composable
private fun SongInfoRow(label: String, value: String?) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = ACTION_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
            color = onSurface.copy(alpha = 0.6f),
        )
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (value == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    color = onSurface.copy(alpha = 0.5f),
                    strokeWidth = 1.75.dp,
                )
            } else {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                    color = onSurface,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}
