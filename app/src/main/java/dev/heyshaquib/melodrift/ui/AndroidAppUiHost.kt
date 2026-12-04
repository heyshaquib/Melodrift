package dev.heyshaquib.melodrift.ui

import dev.heyshaquib.melodrift.data.canvas.CanvasArtwork
import dev.heyshaquib.melodrift.data.settings.AppSettings

/** The shared pages' settings, answered from the device's own stores. */
object AndroidAppUiHost : AppUiHost {
    override val swipeToPlayNext = AppSettings.swipeToPlayNext
    override val pinnedPlaylists = AppSettings.pinnedPlaylists
    override val librarySort = AppSettings.librarySort

    override suspend fun releaseMotion(album: String, artist: String): CanvasArtwork? = null

    override suspend fun artistMotion(browseId: String, artistName: String): CanvasArtwork? = null
}
