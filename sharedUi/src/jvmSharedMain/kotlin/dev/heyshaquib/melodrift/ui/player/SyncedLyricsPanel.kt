package dev.heyshaquib.melodrift.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.playback.PlaybackPosition

/**
 * [LyricsPanel] for a screen in another module — the Android TV app's — that
 * only holds a [PlaybackPosition]: builds the lyric playhead from it, so the
 * internal playhead type never has to leave this module.
 */
@Composable
fun SyncedLyricsPanel(
    lines: List<LyricLine>,
    trackKey: String,
    position: PlaybackPosition,
    looking: Boolean,
    isPlaying: Boolean,
    onSeekToLine: (Long) -> Unit,
    /** See [LyricsPanel]'s own: the sung line held mid-panel, not at its top. */
    centerFocus: Boolean = false,
    subLines: List<LyricLine>? = null,
    translationProgress: State<Float>? = null,
    modifier: Modifier = Modifier,
) {
    LyricsPanel(
        lines = lines,
        subLines = subLines,
        trackKey = trackKey,
        playhead = rememberLyricPlayhead(position, trackKey),
        looking = looking,
        isPlaying = isPlaying,
        onSeekToLine = onSeekToLine,
        controlsOpen = true,
        onRevealControls = {},
        onHideControls = {},
        translationProgress = translationProgress,
        centerFocus = centerFocus,
        modifier = modifier,
    )
}
