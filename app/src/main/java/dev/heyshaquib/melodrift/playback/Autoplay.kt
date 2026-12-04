package dev.heyshaquib.melodrift.playback

import dev.heyshaquib.melodrift.data.model.Song

/** Most AutoPlay-suggested tracks kept queued ahead of the current one at once. */
const val MAX_QUEUED_AUTOPLAY = 10

/**
 * Whether AutoPlay should forget its last seed and try the current track again.
 */
fun autoplayQueueNeedsRefresh(
    enabled: Boolean,
    repeatAll: Boolean,
    currentIndex: Int,
    itemCount: Int,
    loadInProgress: Boolean,
): Boolean = enabled &&
    !repeatAll &&
    !loadInProgress &&
    currentIndex >= 0 &&
    currentIndex == itemCount - 1

/** Offline-only player: no remote AutoPlay radio recommendations. */
suspend fun loadAutoplayTracks(
    @Suppress("UNUSED_PARAMETER") existing: List<Song>,
    @Suppress("UNUSED_PARAMETER") seedSong: Song,
    @Suppress("UNUSED_PARAMETER") limit: Int = MAX_QUEUED_AUTOPLAY,
): Result<List<Song>> = Result.success(emptyList())
