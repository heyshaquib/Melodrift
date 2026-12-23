package dev.heyshaquib.melodrift

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.automirrored.rounded.Sort
import dev.heyshaquib.melodrift.ui.haptics.Haptic
import dev.heyshaquib.melodrift.ui.haptics.rememberHaptics
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.heyshaquib.melodrift.data.LocalMediaRepository
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.NerdStats
import dev.heyshaquib.melodrift.data.TrackLog
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.DetailPage
import dev.heyshaquib.melodrift.data.model.HomeLayout
import dev.heyshaquib.melodrift.data.model.HomeSectionPref
import dev.heyshaquib.melodrift.data.model.HomeShelf
import dev.heyshaquib.melodrift.data.model.LikeStatus
import dev.heyshaquib.melodrift.data.model.PlaybackSourceType
import dev.heyshaquib.melodrift.data.model.SearchFilter
import dev.heyshaquib.melodrift.data.model.SearchResult
import dev.heyshaquib.melodrift.data.model.ShelfItem
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.UiState
import dev.heyshaquib.melodrift.data.model.openableArtists
import dev.heyshaquib.melodrift.data.model.withoutVideos
import dev.heyshaquib.melodrift.data.model.UserPlaylist
import dev.heyshaquib.melodrift.data.model.toSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import dev.heyshaquib.melodrift.data.model.durationMillis
import dev.heyshaquib.melodrift.data.settings.AccentColor
import dev.heyshaquib.melodrift.data.settings.AlbumsSort
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.data.settings.ArtistsSort
import dev.heyshaquib.melodrift.data.settings.BitPerfectMode
import dev.heyshaquib.melodrift.data.settings.GenresSort
import dev.heyshaquib.melodrift.data.settings.LibrarySection
import dev.heyshaquib.melodrift.data.settings.LibrarySort
import dev.heyshaquib.melodrift.data.settings.MadeForYouSort
import dev.heyshaquib.melodrift.data.settings.PlaylistsSort
import dev.heyshaquib.melodrift.data.settings.SongsSort
import dev.heyshaquib.melodrift.data.settings.ThemeMode
import dev.heyshaquib.melodrift.ui.components.DacVolumeHud
import dev.heyshaquib.melodrift.ui.components.DacVolumeKeys
import dev.heyshaquib.melodrift.ui.components.CupertinoSlideNavHost
import dev.heyshaquib.melodrift.ui.components.CupertinoTransitionKind
import dev.heyshaquib.melodrift.ui.components.LocalOverlayUnderlayController
import dev.heyshaquib.melodrift.ui.components.LocalPlayingBarsMotion
import dev.heyshaquib.melodrift.ui.components.OverlayUnderlayContainer
import dev.heyshaquib.melodrift.ui.components.OverlayUnderlayController
import dev.heyshaquib.melodrift.ui.components.SettingsFamilyRouteContent
import dev.heyshaquib.melodrift.ui.components.SettingsSheetHost
import dev.heyshaquib.melodrift.ui.components.buildMainNavDestinations
import dev.heyshaquib.melodrift.ui.components.isSettingsSheetContentRoute
import dev.heyshaquib.melodrift.ui.components.partitionSettingsStack
import dev.heyshaquib.melodrift.ui.motion.CardZoomAnchor
import dev.heyshaquib.melodrift.ui.motion.CardZoomOrigin
import dev.heyshaquib.melodrift.ui.motion.MORNYE_MINI_LANDING_DIP_MAX_DP
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion
import dev.heyshaquib.melodrift.ui.components.handleDacVolumeKey
import dev.heyshaquib.melodrift.ui.components.VolumeHud
import dev.heyshaquib.melodrift.ui.navigation.AppDestination
import dev.heyshaquib.melodrift.ui.navigation.AppRoute
import dev.heyshaquib.melodrift.ui.screens.EqualizerPresetPage
import dev.heyshaquib.melodrift.ui.screens.SettingsAboutPage
import dev.heyshaquib.melodrift.ui.screens.SettingsChoicePage
import dev.heyshaquib.melodrift.ui.screens.EqualizerScreen
import dev.heyshaquib.melodrift.ui.screens.HistoryScreen
import dev.heyshaquib.melodrift.ui.screens.SettingsScreen
import dev.heyshaquib.melodrift.ui.screens.SettingsSurfaceTheme
import dev.heyshaquib.melodrift.ui.screens.settingsCanvasColor
import dev.heyshaquib.melodrift.playback.LinkRequest
import dev.heyshaquib.melodrift.playback.MusicLink
import dev.heyshaquib.melodrift.playback.PlayerDeepLink
import dev.heyshaquib.melodrift.playback.QueueBuilder
import dev.heyshaquib.melodrift.playback.QueueCoordinator
import dev.heyshaquib.melodrift.playback.QueueCoordinator.asQueueEntry
import dev.heyshaquib.melodrift.playback.QueueShuffle
import dev.heyshaquib.melodrift.playback.QueueSource
import dev.heyshaquib.melodrift.data.model.QueueTier
import dev.heyshaquib.melodrift.playback.autoplaySectionStart
import dev.heyshaquib.melodrift.playback.moveQueueEntryToUser
import dev.heyshaquib.melodrift.playback.replayFromHistory
import dev.heyshaquib.melodrift.playback.QueueScreenUndo
import dev.heyshaquib.melodrift.playback.removeQueueItemWithUndo
import dev.heyshaquib.melodrift.playback.removeQueueEntriesWithUndo
import dev.heyshaquib.melodrift.playback.clearUserQueueWithUndo
import dev.heyshaquib.melodrift.playback.undoQueueEdit
import dev.heyshaquib.melodrift.playback.playSongs
import dev.heyshaquib.melodrift.playback.BoundedQueuePlanner
import dev.heyshaquib.melodrift.playback.playBoundedContext
import dev.heyshaquib.melodrift.playback.contextEntryKey
import dev.heyshaquib.melodrift.playback.toMediaItem
import dev.heyshaquib.melodrift.playback.toSong
import dev.heyshaquib.melodrift.playback.toggleAutoplay
import dev.heyshaquib.melodrift.playback.toggleShuffle
import dev.heyshaquib.melodrift.playback.audio.bitperfect.BitPerfectOutput
import dev.heyshaquib.melodrift.ui.components.ArtistPickerDialog
import dev.heyshaquib.melodrift.ui.components.BrowseActionsMenu
import dev.heyshaquib.melodrift.ui.components.BrowseTarget
import dev.heyshaquib.melodrift.ui.components.ConfirmationAlert
import dev.heyshaquib.melodrift.ui.components.PlaylistPickerSheet
import dev.heyshaquib.melodrift.ui.components.QueuePlaylistPicker
import dev.heyshaquib.melodrift.ui.components.ReorderPlaylistPage
import dev.heyshaquib.melodrift.ui.components.LongPressOrigin
import dev.heyshaquib.melodrift.ui.components.MornyeDialogOverlay
import dev.heyshaquib.melodrift.ui.components.MORNYE_MENU_PANEL_INITIAL_SCALE
import dev.heyshaquib.melodrift.ui.components.MenuAnchor
import dev.heyshaquib.melodrift.ui.components.menuAnchor
import dev.heyshaquib.melodrift.ui.components.IosMenuPopover
import dev.heyshaquib.melodrift.ui.components.SongActionsMenu
import dev.heyshaquib.melodrift.ui.components.HeldContextMenu
import dev.heyshaquib.melodrift.ui.components.HeldItem
import androidx.media3.session.MediaController
import dev.heyshaquib.melodrift.playback.rememberMediaController
import dev.heyshaquib.melodrift.playback.rememberPlayerState
import dev.heyshaquib.melodrift.ui.MainViewModel
import dev.heyshaquib.melodrift.ui.components.BottomFadeScrim
import dev.heyshaquib.melodrift.ui.components.TopFadeBlur
import dev.heyshaquib.melodrift.ui.components.FloatingBarsTapGuard
import dev.heyshaquib.melodrift.ui.components.BottomTab
import dev.heyshaquib.melodrift.ui.components.FLOATING_BAR_MAX_WIDTH
import dev.heyshaquib.melodrift.ui.components.FloatingBottomBar
import dev.heyshaquib.melodrift.ui.components.GlassNavBar
import dev.heyshaquib.melodrift.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import dev.heyshaquib.melodrift.ui.components.AccentDoneCircleButton
import dev.heyshaquib.melodrift.ui.components.ArtworkCircleAction
import dev.heyshaquib.melodrift.ui.components.ArtworkPageActions
import dev.heyshaquib.melodrift.ui.components.FrostedTopBar
import dev.heyshaquib.melodrift.ui.components.LocalAppBackdrop
import dev.heyshaquib.melodrift.ui.components.LocalLiquidGlassEnabled
import dev.heyshaquib.melodrift.ui.components.backdrop.backdrops.LayerBackdrop
import dev.heyshaquib.melodrift.ui.components.backdrop.backdrops.layerBackdrop
import dev.heyshaquib.melodrift.ui.components.backdrop.backdrops.rememberLayerBackdrop
import dev.heyshaquib.melodrift.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import dev.heyshaquib.melodrift.ui.components.backdrop.backdrops.snapshotBackdropSource
import dev.heyshaquib.melodrift.ui.components.isGlassSupported
import dev.heyshaquib.melodrift.ui.components.MiniPlayer
import dev.heyshaquib.melodrift.ui.components.QueueActionNotice
import dev.heyshaquib.melodrift.ui.components.QueueActionNoticeHost
import dev.heyshaquib.melodrift.ui.components.TopBarSettingsButton
import dev.heyshaquib.melodrift.ui.components.SearchField
import dev.heyshaquib.melodrift.ui.components.optimizedHazeEffect
import dev.heyshaquib.melodrift.ui.components.topBarContentPadding
import dev.heyshaquib.melodrift.ui.components.topBarHeight
import dev.heyshaquib.melodrift.ui.components.AppLanguageDialog
import dev.heyshaquib.melodrift.ui.components.HomeLayoutDialog
import dev.heyshaquib.melodrift.ui.components.LibrefmEndpointHost
import dev.heyshaquib.melodrift.ui.components.LibrefmSignInHost
import dev.heyshaquib.melodrift.ui.components.ListenBrainzTokenHost
import dev.heyshaquib.melodrift.ui.components.LyricsSourcesDialog
import dev.heyshaquib.melodrift.ui.components.TranslationLanguageDialog
import dev.heyshaquib.melodrift.ui.icons.MelodriftIcons
import androidx.media3.common.Player
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.model.PLAYLISTS_SHELF
import dev.heyshaquib.melodrift.data.model.TopPick
import dev.heyshaquib.melodrift.data.model.TopPickKind
import dev.heyshaquib.melodrift.data.profile.LocalProfileStore
import dev.heyshaquib.melodrift.data.profile.ProfileOverviewStore
import dev.heyshaquib.melodrift.data.profile.ProfileSnapshot
import dev.heyshaquib.melodrift.data.stats.ListeningRhythmStore
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import dev.heyshaquib.melodrift.ui.profile.ProfileEditScreen
import dev.heyshaquib.melodrift.ui.profile.ProfileScreen
import dev.heyshaquib.melodrift.ui.profile.ProfileShareScreen
import dev.heyshaquib.melodrift.ui.player.NowPlayingScreen
import dev.heyshaquib.melodrift.ui.player.QueueAutoMixPill
import dev.heyshaquib.melodrift.ui.player.rememberMiniAutoMixArtwork
import dev.heyshaquib.melodrift.ui.player.QueueBulkAction
import kotlinx.coroutines.CompletableDeferred
import dev.heyshaquib.melodrift.ui.player.MixViewRequest
import dev.heyshaquib.melodrift.ui.player.PlayerSheetMotion
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import dev.heyshaquib.melodrift.ui.components.MiniPlayerPull
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.layout.onSizeChanged
import dev.heyshaquib.melodrift.ui.player.LocalPlayerDock
import dev.heyshaquib.melodrift.ui.player.PlayerDock
import dev.heyshaquib.melodrift.ui.screens.DetailScreen
import dev.heyshaquib.melodrift.ui.screens.sortedForDetail
import dev.heyshaquib.melodrift.ui.screens.LocalFolder
import dev.heyshaquib.melodrift.ui.screens.LocalFolderState
import dev.heyshaquib.melodrift.ui.screens.LocalFolderTab
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.vector.ImageVector
import dev.heyshaquib.melodrift.ui.screens.localizedLabel
import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.library.LocalArtistPictureStore
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.library.LocalMadeForYou
import dev.heyshaquib.melodrift.data.toGroup
import dev.heyshaquib.melodrift.data.settings.LibraryViewType
import dev.heyshaquib.melodrift.data.settings.LocalMusicSort
import dev.heyshaquib.melodrift.ui.screens.HomeScreen
import dev.heyshaquib.melodrift.ui.screens.LibraryGridPage
import dev.heyshaquib.melodrift.ui.screens.SearchScreen
import dev.heyshaquib.melodrift.ui.screens.localizeShelfTitle
import dev.heyshaquib.melodrift.ui.screens.library.AlbumsMoreMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.AlbumsSortMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.MadeForYouMoreMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.MadeForYouScreen
import dev.heyshaquib.melodrift.ui.screens.MadeForYouSortMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.ArtistsSortMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.FoldersSortMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.GenresSortMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.LibraryAlbumsScreen
import dev.heyshaquib.melodrift.ui.screens.library.LibraryArtistsScreen
import dev.heyshaquib.melodrift.ui.screens.library.LibraryFoldersScreen
import dev.heyshaquib.melodrift.ui.screens.library.LibraryGenresScreen
import dev.heyshaquib.melodrift.ui.screens.library.LibraryPlaylistsScreen
import dev.heyshaquib.melodrift.ui.screens.library.LibraryRootScreen
import dev.heyshaquib.melodrift.ui.screens.library.LibrarySongsScreen
import dev.heyshaquib.melodrift.ui.screens.library.PlaylistsMoreMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.PlaylistsSortMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.SongsMoreMenuOverlay
import dev.heyshaquib.melodrift.ui.screens.library.SongsSortMenuOverlay
import dev.heyshaquib.melodrift.data.settings.SongSort
import dev.heyshaquib.melodrift.ui.onboarding.OnboardingScreen
import dev.heyshaquib.melodrift.ui.replay.ReplayScreen
import dev.heyshaquib.melodrift.ui.replay.cards
import dev.heyshaquib.melodrift.ui.replay.ReplayShareSheet
import dev.heyshaquib.melodrift.ui.replay.ReplayStories
import dev.heyshaquib.melodrift.ui.replay.ReplayStoryPage
import dev.heyshaquib.melodrift.ui.replay.rememberReplayState
import dev.heyshaquib.melodrift.ui.theme.MelodriftTheme
import dev.heyshaquib.melodrift.ui.theme.rememberArtworkPalette
import dev.heyshaquib.melodrift.ui.theme.SystemBarIcons
import dev.heyshaquib.melodrift.ui.utils.guardSheetFromContentTouches
import dev.heyshaquib.melodrift.ui.utils.rememberIosOverscrollFactory
import dev.heyshaquib.melodrift.ui.performance.resolvePerformanceRefreshRate
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.util.Locale

/** How much of an artist page's header scrolls away before the top fade begins. */
private const val TOP_FADE_START = 0.55f

/** How much of the header's height the fade takes to reach full strength. */
private const val TOP_FADE_RAMP = 0.3f

/** Duration of the smooth scroll-to-top animation in milliseconds. */
private const val SCROLL_TO_TOP_DURATION_MS = 550

/** Number of items above which we treat a list as "far" and do a bounded jump near the top. */
private const val FAR_LIST_THRESHOLD = 15

internal fun shouldSkipAfterDislike(
    previousStatus: LikeStatus,
    targetVideoId: String,
    currentVideoId: String?,
): Boolean = previousStatus != LikeStatus.DISLIKE && targetVideoId == currentVideoId

/**
 * [shown] keeps [page]'s own order: every entry is the page's, in the page's
 * sequence, though a search may have left some out. A sort breaks that, and
 * then the page snapshot can't stand in for the list on screen (#1141).
 */
internal fun inPageOrder(shown: List<String>, page: List<String>): Boolean {
    val rest = page.iterator()
    return shown.all { key -> rest.asSequence().any { it == key } }
}


class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Before the composition, so a cold launch from a widget's artwork has
        // the request already standing by the time MelodriftApp first reads it.
        PlayerDeepLink.consume(intent)
        // Likewise for a link tapped or shared from another app — see [MusicLink].
        MusicLink.consume(intent)
        setContent {
            val theme by AppSettings.themeMode.collectAsStateWithLifecycle()
            val accentColor by AppSettings.accentColor.collectAsStateWithLifecycle()
            val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
            val highPerformance by AppSettings.highPerformanceMode.collectAsStateWithLifecycle()
            val liquidGlassEnabled by AppSettings.liquidGlass.collectAsStateWithLifecycle()
            val iosOverscrollFactory = rememberIosOverscrollFactory()
            val performanceRefreshRate by AppSettings.performanceRefreshRate.collectAsStateWithLifecycle()
            val composeView = LocalView.current
            LaunchedEffect(highPerformance, performanceRefreshRate, composeView) {
                applyPerformanceMode(highPerformance, performanceRefreshRate, composeView)
            }
            val darkTheme = when (theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            MelodriftTheme(darkTheme = darkTheme, font = appFont, accent = accentColor) {
                // The glass surfaces sample this layer, and a layer records only
                // what is drawn into it — which, for BitChord, is a page that
                // paints no background of its own. Everywhere a page is not
                // showing artwork the recording is transparent, so the glass had
                // nothing to blur there and you saw straight through it to the
                // sharp page underneath: album art came through the bar blurred
                // and text came through it untouched. The window's background is
                // the floor the pages have always been drawn against, so it is
                // laid down here too and the recording is opaque like the screen.
                val windowBackground = MaterialTheme.colorScheme.background
                val paintBackdrop: ContentDrawScope.() -> Unit = remember(windowBackground) {
                    {
                        drawRect(windowBackground)
                        drawContent()
                    }
                }
                val appBackdrop = rememberLayerBackdrop(onDraw = paintBackdrop)
                CompositionLocalProvider(
                    LocalOverscrollFactory provides iosOverscrollFactory,
                    LocalLiquidGlassEnabled provides liquidGlassEnabled,
                    LocalAppBackdrop provides appBackdrop,
                ) {
                // The window's width, measured rather than asked for.
                //
                // `Configuration.screenWidthDp` is the wrong question here: in a
                // freeform or desktop window it can report the display rather
                // than the window it is actually in, and it lands a beat late
                // when that window is dragged. The layout downstream splits in
                // two on the strength of this number and sizes both halves from
                // it, so a stale one is a player pane sized for a window that no
                // longer exists and a page squeezed to a sliver to pay for it.
                // A measured constraint cannot be stale — it is the very width
                // the split is about to be laid out in.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    MelodriftApp(
                        darkTheme = darkTheme,
                        windowWidth = maxWidth,
                        windowHeight = maxHeight,
                        appBackdrop = appBackdrop,
                    )
                }
                }
            }
        }
    }

    /**
     * The volume keys move the DAC's own volume while direct USB output owns
     * it: Android's music stream no longer reaches that DAC, so the system
     * volume would change nothing anyone hears. Handled here rather than left
     * to the media session so the app's own HUD answers instead of Android's
     * remote-volume panel; in the background the session takes them. A sheet
     * in a window of its own asks the same through [DacVolumeKeys].
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        handleDacVolumeKey(event) || super.dispatchKeyEvent(event)

    /**
     * Requests a window refresh rate without forcing a display mode or
     * resolution. Android may still lower it for temperature, battery state or
     * hardware limits, which is why Settings describes this as a preference.
     */
    private fun applyPerformanceMode(enabled: Boolean, refreshRate: Int, composeView: View) {
        val supportedRefreshRate = composeView.display.resolvePerformanceRefreshRate(refreshRate)
        window.attributes = window.attributes.apply {
            preferredRefreshRate = if (enabled) supportedRefreshRate.toFloat() else 0f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            composeView.requestedFrameRate = if (enabled) {
                supportedRefreshRate.toFloat()
            } else {
                View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    /**
     * The other half of the relay. This activity is `singleTask`, so once it is
     * running a second tap on the widget does not rebuild anything — it arrives
     * here, and [onCreate] never runs again.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Replaces what getIntent() returns, so the extra this consumes is the
        // one that just arrived and not the one the task was started with.
        setIntent(intent)
        PlayerDeepLink.consume(intent)
        MusicLink.consume(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MelodriftApp(
    darkTheme: Boolean,
    /** The width of the window this is laid out in — see the call site. */
    windowWidth: Dp,
    /**
     * The window's height, measured the same way and for the same reason as
     * [windowWidth] — and needed alongside it for exactly one thing: telling
     * a portrait window apart from a landscape one. Width alone can't; a
     * big tablet's portrait width comfortably clears a phone's landscape
     * width, so the two-column player (see [landscapePlayerAvailable])
     * would fire in portrait too if it only ever asked about width.
     */
    windowHeight: Dp,
    appBackdrop: LayerBackdrop,
    viewModel: MainViewModel = viewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val clipboard = LocalClipboard.current
    val hazeState = remember { HazeState() }
    val settingsHazeState = remember { HazeState() }
    // Recording the backdrop layer costs a draw pass, so it only runs when a
    // liquid-glass surface (the nav bar or artwork-page back button) can sample it.
    val glassActive = LocalLiquidGlassEnabled.current && isGlassSupported()
    // "Reduce dynamic blur" keeps the glass bar's *shape* — the folding
    // now-playing-and-tabs component is a layout, not an effect, and dropping
    // back to the two stacked bars would be answering a question about material
    // with a different screen. What it drops is the sampling: the surfaces fill
    // solid (see [Modifier.liquidGlass]) and the whole-page layer recording
    // below goes with them, which is the part that costs a draw pass.
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val progressiveBlur by AppSettings.progressiveBlur.collectAsStateWithLifecycle()
    val glassSamplesBackdrop = glassActive && !reduceDynamicBlur
    // What folds [GlassNavBar] between its expanded and inline shapes. Held here
    // rather than inside the bar because the page's scroll is what drives it,
    // and the page is a sibling of the bar rather than a child.
    val navBarScroll = rememberFloatingTabBarScrollConnection()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    if (selectedTab !in TAB_HOME..TAB_SEARCH) selectedTab = TAB_HOME
    LaunchedEffect(selectedTab) {
        if (selectedTab == TAB_SEARCH) viewModel.loadLibrarySongs()
    }
    /**
     * Whether the player's sheet is up. The player is always a full-screen
     * take-over raised over the page, on every window size — the library
     * stays full-screen behind a mini player rather than losing a lane to a
     * permanent pane.
     */
    var showNowPlaying by remember { mutableStateOf(false) }
    // The DAC's own volume while direct USB output owns it; the full player
    // has its own bar for that, so the HUD stays out of its way.
    androidx.compose.runtime.SideEffect { VolumeHud.suppressed = showNowPlaying }
    // The Top Picks and mood artwork loop forever; nobody sees it with the
    // app in the background or Now Playing pulled up over the page.
    val appForeground = dev.heyshaquib.melodrift.ui.rememberIsForeground()
    val artworkMotion = appForeground && !showNowPlaying
    // Top Picks turns over each hour; coming back to the app after a
    // turn-over is an open too.
    LaunchedEffect(appForeground) {
        if (appForeground) viewModel.refreshTopPicksIfStale()
    }
    // Where the two ends of opening and closing the player meet: the mini
    // player's cover reports itself here, the sheet its offset, and the player
    // flies its artwork between them — see [PlayerDock].
    val playerDock = remember { PlayerDock() }
    // Who moves the player sheet when the app does rather than M3: a tap's
    // open, the pull up from the mini player, and every close — see
    // [PlayerSheetMotion].
    val playerSheetScope = rememberCoroutineScope()
    val playerSheetMotion = remember {
        PlayerSheetMotion(
            scope = playerSheetScope,
            dock = playerDock,
            shown = { showNowPlaying },
            setShown = { showNowPlaying = it },
        )
    }
    playerSheetMotion.windowInfo = LocalWindowInfo.current
    playerSheetMotion.motionPace = rememberMotionPace()
    // Whether a portrait player fully up has the page covered. Derived, so the
    // page's draw below hears when that flips rather than on every frame of the
    // sheet's travel: read straight off the fraction, each of those frames
    // redrew the page's whole window behind the player, glass and blurs and all.
    val coveredByPlayer by remember {
        derivedStateOf { showNowPlaying && playerDock.attached && playerDock.openFraction() >= 1f }
    }
    // "Reduce animation" keeps the player as it always was: M3's own slide up
    // and down, its own scrim and window animations, no pull from the mini
    // player and no artwork flying between the two. Everything below that
    // takes part in the docking asks for [activeDock] / this, never for the
    // dock or the motion directly.
    val reducePlayerMotion by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemMotionDisabled = rememberReduceMotion()
    val activeDock = playerDock.takeIf { !reducePlayerMotion }
    playerSheetMotion.reduceMotion = reducePlayerMotion || systemMotionDisabled
    with(LocalDensity.current) {
        playerSheetMotion.flingVelocity = PLAYER_PULL_FLING_VELOCITY.toPx()
        playerSheetMotion.landingDipMaxPx = MORNYE_MINI_LANDING_DIP_MAX_DP.dp.toPx()
    }
    // How the app takes the player down, whatever for: a back press, or a page
    // opened from inside it. Set straight to false, the sheet left in one frame
    // on its window's own exit animation — the old fast drop, with a copy of the
    // artwork slipping down out of the mini player's cover after it.
    val dismissPlayer: () -> Unit = {
        if (reducePlayerMotion) showNowPlaying = false else playerSheetMotion.close()
    }
    // The far end of the relay from a widget's artwork. Cleared here rather than
    // where it was set, so the request is spent by being served — see
    // [PlayerDeepLink.handled]. The sheet itself is gated on there being a track,
    // so on a cold launch this simply arms it and it opens as the controller
    // connects.
    val openPlayerRequested by PlayerDeepLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(openPlayerRequested) {
        if (openPlayerRequested) {
            showNowPlaying = true
            PlayerDeepLink.handled()
        }
    }
    // Replay: the page (a route on the back stack — see [AppNavigator]), the
    // stories over it, and the share sheet over those. Closing one has to
    // reveal what it was opened from.
    // Library cards use the same Replay page as every other entry point, but
    // category cards ask it to start at their matching ranked section.
    var replayLandingPage by rememberSaveable { mutableStateOf(ReplayStoryPage.INTRO) }
    var replayStory by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var showReplayShare by rememberSaveable { mutableStateOf(false) }
    /** Which story card the share sheet is for, or null for the whole Replay. */
    var replaySharePage by rememberSaveable { mutableStateOf<ReplayStoryPage?>(null) }
    var showProfileShare by rememberSaveable { mutableStateOf(false) }
    var profileEditCloseHandler by remember { mutableStateOf<(() -> Unit)?>(null) }
    // The Replay year story, opened from its button on Home, and the card of it
    // the share sheet is up for. Apart from the ordinary Replay's, because the
    // year story is drawn from a calendar year rather than the page's period.
    var yearStoryOpen by rememberSaveable { mutableStateOf(false) }

    // Hosted here rather than inside SourcesScreen so its frosted card has
    // something to blur: that screen is drawn inside the `hazeSource` subtree,
    // and a haze effect sampling the layer it is itself part of renders with no
    // background at all. Hosting it here also puts the scrim over the tab bar
    // and the mini player, like every other alert in the app.
    var confirmBitPerfect by remember { mutableStateOf<BitPerfectMode?>(null) }
    var confirmFixedVolume by remember { mutableStateOf(false) }
    var librarySortMenuOpen by remember { mutableStateOf(false) }
    var showHomeLayoutEditor by remember { mutableStateOf(false) }
    var showAppLanguage by remember { mutableStateOf(false) }
    var showLyricsSources by remember { mutableStateOf(false) }
    var showTranslationLanguage by remember { mutableStateOf(false) }
    var showLibrefmLogin by remember { mutableStateOf(false) }
    var showLibrefmEndpoint by remember { mutableStateOf(false) }
    var showListenBrainzToken by remember { mutableStateOf(false) }
    var songActions by remember { mutableStateOf<Song?>(null) }
    var showLyricsOffset by remember { mutableStateOf(false) }
    var pendingLyricsImportTrackKey by remember { mutableStateOf<String?>(null) }
    val lyricsImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val trackKey = pendingLyricsImportTrackKey ?: return@rememberLauncherForActivityResult
        pendingLyricsImportTrackKey = null
        if (uri != null) {
            viewModel.importLyricsForTrack(trackKey, uri)
        }
    }
    /**
     * Whether the track menu that is up was opened from the player.
     *
     * Its copy of the menu carries rows nothing else offers — a sleep timer,
     * the track log, share — and until now "opened from the player" and "the
     * player is on screen" were the same sentence, because the player was a
     * sheet and nothing else could be up behind it. On a tablet the player is
     * never *the* thing on screen: it is always beside whatever is, so the
     * question has to be answered by whoever opened the menu.
     */
    var menuFromPlayer by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from a row in the player's queue. */
    var menuFromQueue by remember { mutableStateOf(false) }
    /** Whether the track menu was opened from the History screen. */
    var menuFromHistory by remember { mutableStateOf(false) }
    /**
     * The row or card that was held to open the track menu, or null when it
     * was opened any other way. Non-null lifts that item into
     * [HeldContextMenu]; null hangs the menu off [songMenuAnchor] instead —
     * which is what the ⋮ on the very same row opens.
     */
    var songMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋮ or ⋯ the track menu was opened from, for [IosMenuPopover] to hang off. */
    var songMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    var songMenuAnchorId by remember { mutableLongStateOf(0L) }
    /**
     * A still of the player for its ⋯ menu to blur — see the player's sheet
     * below. Up here so the tap that opens the menu can ask for it: asked any
     * later, the picture is read back on a frame of the menu's spring.
     */
    val playerBackdrop = rememberSnapshotBackdrop()
    /**
     * The same for a ⋮ or ⋯ menu over a page: a still of everything under it —
     * the page, its bars, the mini player — blurred under the panel. The
     * page's live haze, under a panel growing on a spring, was re-cut and
     * rescaled with it on every frame: the blur swam against the panel's
     * growth, and the whole page was rendered again for it each time.
     */
    val pageBackdrop = rememberSnapshotBackdrop()
    /** Holding a row anywhere but the player — the menu without the player's rows. */
    val openSongMenu: (Song) -> Unit = { song ->
        menuFromPlayer = false
        menuFromQueue = false
        songMenuOrigin = LongPressOrigin.consume()
        val anchored = MenuAnchor.consumeAnchored()
        songMenuAnchor = anchored?.bounds
        songMenuAnchorId = anchored?.id ?: 0L
        songActions = song
    }
    /** Holding the mini-player pill lifts it into [HeldContextMenu] with player actions. */
    val openMiniPlayerMenu: (Song) -> Unit = { song ->
        menuFromPlayer = true
        menuFromQueue = false
        menuFromHistory = false
        songMenuOrigin = LongPressOrigin.consume()
        songMenuAnchor = null
        songMenuAnchorId = 0L
        songActions = song
    }
    // Whether the player's album/artist lookup (below, for the current track)
    // is still in flight — read by the long-press sheet so it can show a
    // loading row instead of the two just being absent while it waits.
    var linksLoading by remember { mutableStateOf(false) }
    // Which track the playlist picker is adding, or null when it's closed.
    // Separate from [songActions] so the menu can close behind it — the picker
    // is the next step, not a second sheet stacked on the first.
    var playlistTarget by remember { mutableStateOf<Song?>(null) }
    // Which credited artist of a collaboration to open, or null when the picker
    // is closed. Separate from [songActions] for the same reason as
    // [playlistTarget]: the menu closes behind the picker it hands over to.
    var artistPickerTarget by remember { mutableStateOf<Song?>(null) }
    // The album whose complete track list is being added to selected playlists.
    var albumPlaylistTarget by remember { mutableStateOf<BrowseTarget?>(null) }
    var queuePlaylistSongs by remember { mutableStateOf<List<Song>?>(null) }
    var queuePlaylistCompletion by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    // The picker opened from the Library tab, where there is no track and
    // creating the playlist is the whole errand.
    var creatingPlaylist by remember { mutableStateOf(false) }
    // The same two, over the device's own playlists — for a track that is a
    // file on it, and for "New playlist" on Local Music's Playlists tab.
    var offlinePlaylistTarget by remember { mutableStateOf<Song?>(null) }
    var creatingOfflinePlaylist by remember { mutableStateOf(false) }
    // Which album or playlist the collection menu is open on, or null when it
    // is shut. One slot for every surface that can open it — the shelves on
    // three tabs, the search rows, the artist page's carousels, the release
    // page's own overflow — because only one of them can be held at a time.
    var browseActions by remember { mutableStateOf<BrowseTarget?>(null) }
    /** The card held to open [browseActions] — see [songMenuOrigin]. */
    var browseMenuOrigin by remember { mutableStateOf<HeldItem?>(null) }
    /** The ⋯ [browseActions] was opened from — see [songMenuAnchor]. */
    var browseMenuAnchor by remember { mutableStateOf<Rect?>(null) }
    var browseMenuAnchorId by remember { mutableLongStateOf(0L) }
    /** Rename asked for from the menu, which hands it on to a sheet holding only the form. */
    var browseRenameInSheet by remember { mutableStateOf(false) }
    /** The playlist being rearranged, or null when the reorder page is shut. */
    var reorderTarget by remember { mutableStateOf<UserPlaylist?>(null) }
    /** Its entries as YouTube has them now — fetched fresh when the sheet opens. */
    var reorderEntries by remember { mutableStateOf<UiState<List<Song>>>(UiState.Loading) }
    var reorderSaving by remember { mutableStateOf(false) }
    /** An album or playlist: lifted when it was a hold, else hung off the ⋯ that was tapped. */
    val openBrowseMenu: (BrowseTarget) -> Unit = { target ->
        browseMenuOrigin = LongPressOrigin.consume()
        val anchored = MenuAnchor.consumeAnchored()
        browseMenuAnchor = anchored?.bounds
        browseMenuAnchorId = anchored?.id ?: 0L
        browseRenameInSheet = false
        browseActions = target
    }
    val autoplay by AppSettings.autoplay.collectAsStateWithLifecycle()
    val autoplayEnabled = autoplay
    // Set each time the search tab is tapped, which SearchScreen uses as a
    // signal to focus the input field.
    var searchFocusRequested by remember { mutableStateOf(false) }
    val searchFieldFocus = remember { FocusRequester() }
    // Invalidates an in-flight play request when a later play request wins.
    var playRequestGeneration by remember { mutableIntStateOf(0) }

    // The modal player owns light status glyphs and its own contrast scrim.
    // Every other surface follows the theme; Replay's page and stories remain
    // dark artwork either way. So is the welcome, drawn over all of it.
    val onboardingComplete by AppSettings.onboardingComplete.collectAsStateWithLifecycle()
    // Held through the slide away as well, so the glyphs don't turn dark over
    // the mesh while it is still on its way off the screen.
    val onboardingShown = remember { MutableTransitionState(!onboardingComplete) }
    onboardingShown.targetState = !onboardingComplete
    val onboardingVisible = onboardingShown.currentState || onboardingShown.targetState

    // ---- Navigation ----
    // One back stack for every page: the routes pushed over the tabs, and the
    // album / artist / playlist pages interleaved with them — see
    // [AppNavigator]. Whatever was opened last is what is on screen, and back
    // (the gesture or the bar's button alike) undoes exactly that.
    val navigator = viewModel.navigator
    val detailStack by viewModel.detailStack.collectAsStateWithLifecycle()
    val topEntry = navigator.visibleEntry(detailStack.size)
    // An artist's open shelf is drawn by the artist page itself, so it is not a
    // route the page area switches to — only the shelf the page is showing.
    val artistShelfRoute = topEntry?.route as? AppRoute.ArtistShelf
    val visibleEntry = topEntry?.takeIf { artistShelfRoute == null }
    val detailActiveShelf = artistShelfRoute?.shelf
    val navEntriesSnapshot = navigator.entries.toList()
    val settingsPartition = remember(navEntriesSnapshot, detailStack.size, visibleEntry) {
        partitionSettingsStack(
            entries = navEntriesSnapshot,
            detailCount = detailStack.size,
            visibleEntry = visibleEntry,
        )
    }
    var settingsSheetCoversStatusBar by remember { mutableStateOf(false) }

    /** The route on screen, or null when a release page or a tab is. */
    val route = visibleEntry?.route
    /**
     * The release page at the top of its stack, whether or not a route
     * covers it. Most things want [detail] — the one actually on screen.
     */
    val topDetail = detailStack.lastOrNull()
    /** The release page on screen, or null when a route or a tab is. */
    val detail = topDetail?.takeIf { visibleEntry == null }
    val underlayEntry = if (settingsPartition.isOpen) settingsPartition.underlayEntry else visibleEntry
    val underlayRoute = underlayEntry?.route
    val underlayDetail = if (settingsPartition.isOpen) {
        settingsPartition.underlayDetailIndex?.let { detailStack.getOrNull(it) }
    } else {
        detail
    }
    // The reorder list lives on its playlist's page; leaving that page by any
    // route — Back, a tab, another page over it — puts the list away with it.
    LaunchedEffect(detail?.browseId) {
        if (reorderTarget?.browseId != detail?.browseId) reorderTarget = null
    }

    SystemBarIcons(
        dark = !darkTheme &&
            !showNowPlaying &&
            !settingsSheetCoversStatusBar &&
            route != AppRoute.Replay &&
            replayStory == null &&
            !onboardingVisible,
    )

    val homeState by viewModel.home.collectAsStateWithLifecycle()
    val hideRecents by AppSettings.hideRecents.collectAsStateWithLifecycle()
    val hideHomeVideos by AppSettings.hideHomeVideos.collectAsStateWithLifecycle()
    val hideTopPicks by AppSettings.hideTopPicks.collectAsStateWithLifecycle()
    val homeLayout by AppSettings.homeLayout.collectAsStateWithLifecycle()
    // Only what Home draws: Top Picks reads the unfiltered feed from the view model.
    val visibleHomeState = remember(homeState, hideHomeVideos) {
        val loaded = homeState as? UiState.Success
        if (loaded != null && hideHomeVideos) {
            UiState.Success(loaded.data.withoutVideos())
        } else {
            homeState
        }
    }
    val homeLoadingMore by viewModel.homeLoadingMore.collectAsStateWithLifecycle()
    val homeRecentlyPlayedLoading by viewModel.homeRecentlyPlayedLoading.collectAsStateWithLifecycle()
    val topPicks by viewModel.topPicks.collectAsStateWithLifecycle()
    val topPicksLoading by viewModel.topPicksLoading.collectAsStateWithLifecycle()

    val query by viewModel.query.collectAsStateWithLifecycle()
    val libraryState by viewModel.library.collectAsStateWithLifecycle()
    val libraryResults by viewModel.libraryResults.collectAsStateWithLifecycle()
    val localSearchResults by viewModel.localSearchResults.collectAsStateWithLifecycle()
    val searchFilter by viewModel.searchFilter.collectAsStateWithLifecycle()
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val historyState by viewModel.history.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val lyricsSource by viewModel.lyricsSource.collectAsStateWithLifecycle()
    val lyricsChecked by viewModel.lyricsChecked.collectAsStateWithLifecycle()
    val hasImportedLyrics by viewModel.hasImportedLyrics.collectAsStateWithLifecycle()
    val lyricsProviderStates by viewModel.lyricsProviderStates.collectAsStateWithLifecycle()
    val lyricsRevision by LocalIndexStore.lyricsRevision.collectAsStateWithLifecycle()
    val searchScrollReset by viewModel.searchScrollReset.collectAsStateWithLifecycle()
    val releaseLibrary by viewModel.releaseLibrary.collectAsStateWithLifecycle()
    // Local Music, Downloads and the other device folders draw as release
    // pages, but they have no artwork to wash the top inset in, so they keep
    // the plain bar; their top bar trades the overflow for a sort-and-view
    // menu, and keeps the account photo.
    //
    // A downloaded playlist's page is under `local:` too and is none of that: it
    // has a cover and a track list, so it takes the bar every other release page
    // takes — as does an album or artist opened out of a folder. Hence the
    // folder question rather than the prefix.
    val isLocalDetail = detail?.browseId.isDeviceFolder()
    // An album or playlist page: the one whose top bar carries its search,
    // sort and overflow controls.
    val isReleaseDetail = detail != null && !isLocalDetail && detail.type != BrowseType.ARTIST
    // Not keyed on the browse id and not remembered here: each page's choice
    // lives in AppSettings keyed by that page — Spotify-style, one playlist's
    // order never imposes itself on another, and every page keeps its own
    // across visits.
    val detailSongSorts by AppSettings.detailSongSorts.collectAsStateWithLifecycle()
    val songSort = topDetail?.browseId?.let { detailSongSorts[it] } ?: SongSort.DEFAULT
    var songSortMenuOpen by remember { mutableStateOf(false) }
    // A device folder's equivalents — its sort and whether it is a grid —
    // kept apart for Downloads and shared by every other folder, as they
    // always were. Up here because both the page and the top bar's menu read
    // them.
    val downloadedMusicSort by AppSettings.downloadedMusicSort.collectAsStateWithLifecycle()
    val localMusicSort by AppSettings.localMusicSort.collectAsStateWithLifecycle()
    val downloadedMusicViewType by AppSettings.downloadedMusicViewType.collectAsStateWithLifecycle()
    val localMusicViewType by AppSettings.localMusicViewType.collectAsStateWithLifecycle()
    val folderSortOf: (String) -> LocalMusicSort = { id ->
        if (id == "local:downloads") downloadedMusicSort else localMusicSort
    }
    val folderViewTypeOf: (String) -> LibraryViewType = { id ->
        if (id == "local:downloads") downloadedMusicViewType else localMusicViewType
    }
    var folderMenuOpen by remember { mutableStateOf(false) }
    // Whether the open release page's filter box is up. Held out here with the
    // sort control because the button that opens it sits in the top bar beside
    // it, and reset with the page so a filter never follows you to the next one.
    var detailSearching by rememberSaveable(topDetail?.browseId) { mutableStateOf(false) }
    val likeStatuses by viewModel.likeStatuses.collectAsStateWithLifecycle()
    // A device file's heart is the device's Liked playlist, not a YouTube
    // rating: the file has no identity there to rate. One rule for every
    // surface that draws a heart — the player and the track menu alike.
    val offlineLiked by OfflinePlaylists.liked.collectAsStateWithLifecycle()
    val offlinePlaylists by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val offlinePlaylistGroups = remember(offlinePlaylists) { offlinePlaylists.map { it.toGroup() } }
    val likeStatusOf: (Song) -> LikeStatus = { song ->
        val uri = song.localUri
        when {
            uri != null -> if (uri in offlineLiked) LikeStatus.LIKE else LikeStatus.INDIFFERENT
            else -> likeStatuses[song.videoId] ?: LikeStatus.INDIFFERENT
        }
    }
    val toggleLikeOf: (Song) -> Unit = { song ->
        if (song.localUri != null) OfflinePlaylists.toggleLike(song) else viewModel.toggleLike(song.videoId)
    }
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistsLoading by viewModel.playlistsLoading.collectAsStateWithLifecycle()

    val localMusicFolderUri by AppSettings.localMusicFolderUri.collectAsStateWithLifecycle()
    val filterNonMusicAudio by AppSettings.filterNonMusicAudio.collectAsStateWithLifecycle()
    val librarySort by AppSettings.librarySort.collectAsStateWithLifecycle()
    val libraryLayout by AppSettings.libraryLayout.collectAsStateWithLifecycle()
    val playlistsSort by AppSettings.playlistsSort.collectAsStateWithLifecycle()
    val showReplayInPlaylists by AppSettings.showReplayInPlaylists.collectAsStateWithLifecycle()
    val artistsSort by AppSettings.artistsSort.collectAsStateWithLifecycle()
    val albumsSort by AppSettings.albumsSort.collectAsStateWithLifecycle()
    val albumsViewType by AppSettings.albumsViewType.collectAsStateWithLifecycle()
    val songsSort by AppSettings.songsSort.collectAsStateWithLifecycle()
    val songsFavouritesOnly by AppSettings.songsFavouritesOnly.collectAsStateWithLifecycle()
    val madeForYouSort by AppSettings.madeForYouSort.collectAsStateWithLifecycle()
    val genresSort by AppSettings.genresSort.collectAsStateWithLifecycle()
    val foldersSort by AppSettings.foldersSort.collectAsStateWithLifecycle()
    val pinnedPlaylists by AppSettings.pinnedPlaylists.collectAsStateWithLifecycle()

    val librarySongsState by viewModel.librarySongs.collectAsStateWithLifecycle()
    val librarySongs = (librarySongsState as? UiState.Success)?.data.orEmpty()
    val localYearsByKey by viewModel.localYearsByKey.collectAsStateWithLifecycle()
    val localGenresByKey by viewModel.localGenresByKey.collectAsStateWithLifecycle()
    val localPlayCountsByKey by viewModel.localPlayCountsByKey.collectAsStateWithLifecycle()
    val madeForYouItems by viewModel.madeForYou.collectAsStateWithLifecycle()
    val artistPictures by LocalArtistPictureStore.pictures.collectAsStateWithLifecycle()

    var playlistsSortMenuOpen by remember { mutableStateOf(false) }
    var playlistsMoreMenuOpen by remember { mutableStateOf(false) }
    var artistsSortMenuOpen by remember { mutableStateOf(false) }
    var albumsSortMenuOpen by remember { mutableStateOf(false) }
    var albumsMoreMenuOpen by remember { mutableStateOf(false) }
    var songsSortMenuOpen by remember { mutableStateOf(false) }
    var songsMoreMenuOpen by remember { mutableStateOf(false) }
    var madeForYouSortMenuOpen by remember { mutableStateOf(false) }
    var madeForYouMoreMenuOpen by remember { mutableStateOf(false) }
    var genresSortMenuOpen by remember { mutableStateOf(false) }
    var foldersSortMenuOpen by remember { mutableStateOf(false) }
    var editingLibrarySections by rememberSaveable { mutableStateOf(false) }

    // An offline playlist's page is the store's, and follows it: a track
    // removed from its menu, or a like from the player, leaves no stale row.
    LaunchedEffect(topDetail?.browseId, offlinePlaylists) {
        val openPage = topDetail ?: return@LaunchedEffect
        if (openPage.songs !is UiState.Loading && OfflinePlaylists.isOfflinePlaylist(openPage.browseId)) {
            viewModel.reloadLocalDetail(openPage.browseId)
        }
    }
    var handledLibraryFilterSettings by remember {
        mutableStateOf(localMusicFolderUri to filterNonMusicAudio)
    }
    LaunchedEffect(localMusicFolderUri, filterNonMusicAudio) {
        val current = localMusicFolderUri to filterNonMusicAudio
        if (current == handledLibraryFilterSettings) return@LaunchedEffect
        handledLibraryFilterSettings = current
        dev.heyshaquib.melodrift.data.HomeSnapshotStore.clear()
        viewModel.loadLibrarySongs()
        viewModel.loadHome(showRefresh = true)
        val open = topDetail?.browseId
        if (open == "local:all" || LocalGroups.folderOf(open) == "local:all") {
            viewModel.reloadLocalDetail(open!!)
        }
    }
    val controller = rememberMediaController()
    val player = rememberPlayerState(controller)
    val queueUndo by QueueScreenUndo.notice.collectAsStateWithLifecycle()
    val playPauseBusy = player.isLoading
    var queueNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    var queueNoticeId by remember { mutableIntStateOf(0) }
    var queueUndoNotice by remember { mutableStateOf<QueueActionNotice?>(null) }
    LaunchedEffect(queueUndo) {
        queueUndoNotice = queueUndo?.let { notice ->
            queueNoticeId += 1
            QueueActionNotice(queueNoticeId, notice.message)
        }
    }
    val showQueueNotice: (String) -> Unit = { message ->
        queueNoticeId += 1
        queueNotice = QueueActionNotice(queueNoticeId, message)
    }
    LaunchedEffect(queueNotice?.id) {
        val shown = queueNotice ?: return@LaunchedEffect
        delay(3_000)
        if (queueNotice?.id == shown.id) queueNotice = null
    }

    val togglePlayPause: () -> Unit = {
        controller?.let { c ->
            if (c.isPlaying) {
                c.pause()
            } else {
                c.play()
            }
        }
    }
    val shuffleEnabled by QueueShuffle.enabled.collectAsStateWithLifecycle()

    // Lyrics follow whatever is playing; duration lands a beat after the track.
    // Keyed on the lyric settings too, so turning a source on or off, reordering
    // them or changing the syllable preference applies to the track already
    // playing rather than only the next one.
    val syncedLyricsEnabled by AppSettings.syncedLyrics.collectAsStateWithLifecycle()
    val lyricsSources by AppSettings.lyricsSources.collectAsStateWithLifecycle()
    val lyricsSourceOrder by AppSettings.lyricsSourceOrder.collectAsStateWithLifecycle()
    val prioritizeSyllableSync by AppSettings.prioritizeSyllableSync.collectAsStateWithLifecycle()
    LaunchedEffect(
        player.song?.videoId,
        player.song?.title,
        player.song?.artist,
        player.song?.albumName,
        player.song?.localUri,
        player.durationMs,
        syncedLyricsEnabled,
        lyricsSources,
        lyricsSourceOrder,
        prioritizeSyllableSync,
        lyricsRevision,
    ) {
        player.song?.let {
            viewModel.loadLyrics(
                it.videoId,
                it.title,
                it.artist,
                player.durationMs.takeIf { ms -> ms > 0L } ?: it.durationMillis(),
                it.albumName,
                it.localUri,
                lyricsRevision,
            )
        }
    }

    val homeListState = rememberLazyListState()
    val libraryListState = rememberLazyListState()
    val historyListState = rememberLazyListState()
    val libraryShowAllGridState = rememberLazyGridState()
    val searchListState = rememberLazyListState()
    val currentListState = when (selectedTab) {
        TAB_HOME -> homeListState
        TAB_LIBRARY -> libraryListState
        else -> searchListState
    }

    // Pull-to-refresh: the drag lives with the feed, but the indicator is the
    // line under the top bar, so the state has to be visible to both.
    val homePull = rememberPullToRefreshState()
    val libraryPull = rememberPullToRefreshState()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val currentFeed = when {
        route != null || detail != null -> null
        selectedTab == TAB_HOME -> MainViewModel.Feed.HOME
        selectedTab == TAB_LIBRARY -> MainViewModel.Feed.LIBRARY
        else -> null
    }
    // The lead shelf is listening history, so opening Home after playing
    // something is exactly when it needs re-fetching.
    LaunchedEffect(currentFeed) {
        if (currentFeed == MainViewModel.Feed.HOME) viewModel.onHomeShown()
        // Likewise for Library: a playlist created or a song liked since it
        // was last fetched is a change to exactly this page.
        if (currentFeed == MainViewModel.Feed.LIBRARY) viewModel.onLibraryShown()
    }

    val currentPull = when (currentFeed) {
        MainViewModel.Feed.HOME -> homePull
        MainViewModel.Feed.LIBRARY -> libraryPull
        null -> null
    }
    val scrolled by remember(currentListState) {
        derivedStateOf {
            currentListState.firstVisibleItemIndex > 0 ||
                currentListState.firstVisibleItemScrollOffset > 24
        }
    }

    // A pushed album/artist/playlist page has a large header of its own — the
    // sleeve, or an artist's photo running edge to edge — which owns the title
    // until it is scrolled away, exactly as a tab's big heading does. The state
    // is hoisted because the bar lives beside that page rather than inside it,
    // and is rebuilt per page: pushing a second one must not inherit the
    // first's scroll offset.
    // As [detailListState], for Replay: its own large heading owns the title
    // until it is scrolled away, and the bar lives out here rather than on the
    // page. Rebuilt per opening so reopening starts at the top, but kept while
    // that opening is on the stack, so back from a page opened off it returns
    // to where it was.
    val replayEntryId = navigator.entries.lastOrNull { it.route == AppRoute.Replay }?.id
    val replayListState = remember(replayEntryId, replayLandingPage) { LazyListState() }
    val replayScrolled by remember(replayListState) {
        derivedStateOf {
            replayListState.firstVisibleItemIndex > 0 ||
                replayListState.firstVisibleItemScrollOffset > 24
        }
    }

    val profile by LocalProfileStore.profile.collectAsStateWithLifecycle()
    val profileEntryId = navigator.entries.lastOrNull { it.route == AppRoute.Profile }?.id
    val profileListState = remember(profileEntryId) { LazyListState() }
    val profileScrolled by remember(profileListState) {
        derivedStateOf {
            profileListState.firstVisibleItemIndex > 0 ||
                profileListState.firstVisibleItemScrollOffset > 24
        }
    }
    val listeningVer by ListeningStats.changeVersion.collectAsStateWithLifecycle()
    val indexRev by dev.heyshaquib.melodrift.data.localdb.LocalIndexStore.indexRevision.collectAsStateWithLifecycle()
    val rhythmVer by ListeningRhythmStore.changeVersion.collectAsStateWithLifecycle()
    var profileSnapshot by remember { mutableStateOf(ProfileSnapshot()) }
    var profileLoading by remember { mutableStateOf(true) }
    val profileRelevant = route == AppRoute.Settings || route == AppRoute.Profile || showProfileShare
    LaunchedEffect(listeningVer, indexRev, rhythmVer, offlinePlaylists, profileRelevant) {
        if (profileRelevant) {
            profileSnapshot = ProfileOverviewStore.load(
                listeningVersion = listeningVer,
                indexRevision = indexRev,
                rhythmVersion = rhythmVer,
                playlistHash = offlinePlaylists.hashCode(),
            )
            profileLoading = false
        }
    }

    // AnimatedContent keeps the outgoing page composed during its fade. A
    // single state remembered from only the *current* detail id is therefore
    // handed to both the outgoing and incoming LazyColumns for that interval.
    // Compose lazy state is one-layout state: sharing it between those lists
    // can leave the incoming album attached to the disappearing artist/grid
    // layout and unable to consume scroll gestures. Keep one state per page
    // while it is on the navigation stack instead.
    val detailListStates = remember { mutableMapOf<String, LazyListState>() }
    val detailListState = topDetail?.browseId?.let { browseId ->
        detailListStates.getOrPut(browseId) { LazyListState() }
    } ?: remember { LazyListState() }
    // A device folder's tab and selection, kept the same way and for the same
    // reason: an album opened from the folder replaces its page until Back.
    val localFolderStates = remember { mutableMapOf<String, LocalFolderState>() }
    LaunchedEffect(detailStack.map { it.browseId }) {
        val open = detailStack.mapTo(HashSet()) { it.browseId }
        detailListStates.keys.retainAll(open)
        localFolderStates.keys.retainAll(open)
    }
    // Each pushed page's saved state (see the page switcher below), held while
    // the page is on the stack and dropped as it leaves it, so the next visit
    // to the same route starts fresh.
    val pageStates = rememberSaveableStateHolder()
    val pageKeysSeen = remember { mutableSetOf<String>() }
    val livePageKeys = remember(navigator.entries, detailStack) {
        listOf(
            AppDestination.Tab(TAB_HOME).key,
            AppDestination.Tab(TAB_LIBRARY).key,
            AppDestination.Tab(TAB_SEARCH).key,
        ) +
            navigator.entries.map { AppDestination.Route(it).key } +
            detailStack.map { AppDestination.Release(it.browseId).key }
    }
    LaunchedEffect(livePageKeys) {
        val gone = pageKeysSeen.filter { it !in livePageKeys }
        gone.forEach(pageStates::removeState)
        pageKeysSeen.removeAll(gone.toSet())
    }
    val libraryCategoryListStates = remember { mutableMapOf<Long, LazyListState>() }
    val libraryAlbumGridStates = remember { mutableMapOf<Long, LazyGridState>() }
    LaunchedEffect(navigator.entries.map { it.id }) {
        val openIds = navigator.entries.mapTo(HashSet()) { it.id }
        libraryCategoryListStates.keys.retainAll(openIds)
        libraryAlbumGridStates.keys.retainAll(openIds)
    }
    LaunchedEffect(route) {
        playlistsSortMenuOpen = false
        playlistsMoreMenuOpen = false
        artistsSortMenuOpen = false
        albumsSortMenuOpen = false
        albumsMoreMenuOpen = false
        songsSortMenuOpen = false
        songsMoreMenuOpen = false
        madeForYouSortMenuOpen = false
        madeForYouMoreMenuOpen = false
        genresSortMenuOpen = false
        foldersSortMenuOpen = false
        if (route != null || detail != null || selectedTab != TAB_LIBRARY) {
            editingLibrarySections = false
        }
    }
    LaunchedEffect(selectedTab, route, detail) {
        if (route == null && detail == null && selectedTab == TAB_LIBRARY) {
            editingLibrarySections = editingLibrarySections
            viewModel.loadLibrarySongs()
        } else if (editingLibrarySections) {
            editingLibrarySections = false
        }
    }
    val detailTitleDrop = with(LocalDensity.current) { DETAIL_TITLE_DROP.toPx() }
    val detailScrolled by remember(detailListState, detailTitleDrop) {
        derivedStateOf {
            detailListState.firstVisibleItemIndex > 0 ||
                detailListState.firstVisibleItemScrollOffset > detailTitleDrop
        }
    }

    // Held, not rebuilt. `listOf` hands back a new instance on every pass, and a
    // List is not a type the compiler can call stable, so under strong skipping
    // the bar this is handed to compares it by identity, never matches, and so
    // can never skip. This composable re-runs on every frame of a scroll — it
    // reads [scrolled] — which made the whole floating bar, both of its states
    // and every glass surface on them recompose once per frame for the length of
    // a fold. Keyed on the labels so a locale change still rebuilds it.
    val homeLabel = stringResource(R.string.home)
    val libraryLabel = stringResource(R.string.library)
    val searchLabel = stringResource(R.string.search)
    val historyLabel = stringResource(R.string.history)
    val replayLabel = stringResource(R.string.replay)
    val queueLabel = stringResource(R.string.queue)
    val sharedLinkLabel = stringResource(R.string.shared_link)
    val openedFileLabel = stringResource(R.string.opened_file)
    val songsLabel = stringResource(R.string.library_songs)
    val albumsLabel = stringResource(R.string.albums)
    val recentlyAddedLabel = stringResource(R.string.recently_added)
    val updatedTodayLabel = stringResource(R.string.updated_today)
    val tabs = remember(homeLabel, libraryLabel, searchLabel) {
        listOf(
            BottomTab(homeLabel, MelodriftIcons.Home),
            BottomTab(libraryLabel, MelodriftIcons.TabLibrary),
            BottomTab(searchLabel, MelodriftIcons.TabSearch),
        )
    }

    val scope = rememberCoroutineScope()

    fun playFrom(
        allSongs: List<Song>,
        allIndex: Int,
        source: QueueSource,
        boundedContext: Boolean = false,
        continuationToken: String? = null,
    ) {
        val songs = allSongs
        val index = allIndex.coerceAtLeast(0)
        playRequestGeneration++
        scope.launch {
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex

            val bounded = boundedContext || songs.size > BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT
            if (bounded) {
                c.playBoundedContext(songs, index, source, continuationToken)
            } else {
                val result = QueueCoordinator.buildContextQueue(
                    currentTimeline = currentTimeline,
                    currentIndex = currentIndex,
                    newContextSongs = songs,
                    selectedIndex = index,
                    contextSource = source,
                )
                c.playSongs(result.timeline, result.startIndex)
            }
            // Start playback in the mini-player; the user opens the full view by tapping it.
        }
    }
    // Kept for entry points whose rows already carry their origin (notably a
    // collection action fetched before this callback). The explicit wrappers
    // below are preferred because a track's album is not necessarily where it
    // was played from.
    val play: (List<Song>, Int) -> Unit = { songs, index ->
        val first = songs.getOrNull(index)
        val source = QueueSource(
            title = first?.playbackSource ?: first?.albumName ?: queueLabel,
            type = first?.playbackSourceType ?: PlaybackSourceType.QUEUE,
            id = first?.playbackSourceId,
        )
        playFrom(songs, index, source)
    }

    /**
     * Plays a single tapped track from a one-off list (such as Search or Home)
     * as a standalone one-off queue.
     */
    val playRadio: (Song, QueueSource) -> Unit = { song, source ->
        val resolved = viewModel.resolveSong(song)
        playRequestGeneration++
        scope.launch {
            val c = controller ?: return@launch
            val currentTimeline = player.queue.takeIf { it.size == c.mediaItemCount }
                ?: (0 until c.mediaItemCount).map { c.getMediaItemAt(it).toSong() }
            val currentIndex = c.currentMediaItemIndex
            val oneOffQueue = QueueCoordinator.buildOneOffQueue(
                currentTimeline = currentTimeline,
                currentIndex = currentIndex,
                tappedSong = resolved,
                source = source,
            )
            c.playSongs(oneOffQueue, 0)
        }
    }

    val addToQueue: (Song) -> Unit = { song ->
        scope.launch {
            // The end of what the user queued, not the end of the queue: a song
            // asked for by name outranks whatever AutoPlay lined up behind it.
            controller?.let {
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = false,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(resources.getString(R.string.song_added_to_queue))
            }
        }
    }
    val playNext: (Song) -> Unit = { song ->
        scope.launch {
            controller?.let {
                val current = it.currentMediaItem?.toSong()
                val timeline = player.queue.takeIf { q -> q.size == it.mediaItemCount }
                    ?: (0 until it.mediaItemCount).map { idx -> it.getMediaItemAt(idx).toSong() }
                val at = QueueCoordinator.findUserQueueInsertionIndex(
                    timeline = timeline,
                    currentIndex = it.currentMediaItemIndex,
                    isNext = true,
                )
                val queued = song.copy(
                    radioName = current?.radioName,
                    playbackSource = current?.playbackSource ?: queueLabel,
                    playbackSourceType = current?.playbackSourceType ?: PlaybackSourceType.QUEUE,
                    playbackSourceId = current?.playbackSourceId,
                ).asQueueEntry(QueueTier.USER_QUEUE)
                it.addMediaItem(at, queued.toMediaItem())
                showQueueNotice(resources.getString(R.string.song_will_play_next))
            }
        }
    }
    val onSongSwipe: (Song) -> Unit = { song ->
        if (AppSettings.swipeToPlayNext.value) playNext(song) else addToQueue(song)
    }

    /**
     * Opens an artist or release page given its browse id — or, failing that,
     * its name.
     *
     * Replay's charts are the reason this exists. An artist there is counted by
     * *name*, because a name is the only thing every track carries: a browse id
     * rides along only when the row that queued the track happened to have one,
     * which for a home-feed card or an AutoPlay suggestion it does not. So half
     * the rows on a chart would have nothing to open, and a row that does
     * nothing when tapped is worse than a row that isn't tappable — it reads as
     * the app having failed rather than as the app not offering.
     *
     * Searching for the name is what the user would do next anyway, and it is
     * what the app already does to find a video's catalogue release (see
     * [YtMusicRepository.resolveAudio]). A search that finds nothing says so,
     * which is at least an answer.
     */
    fun openByName(
        browseId: String?,
        name: String,
        subtitle: String?,
        type: BrowseType,
        artwork: String? = null,
    ) {
        if (browseId != null) {
            val credit = subtitle ?: resources.getString(
                if (type == BrowseType.ARTIST) R.string.artist else R.string.album,
            )
            viewModel.openDetail(browseId, name, credit, artwork, type)
            return
        }
        Toast.makeText(
            context,
            resources.getString(R.string.couldnt_find, name),
            Toast.LENGTH_SHORT,
        ).show()
    }

    /**
     * A whole album, playlist or library list onto the queue in one go.
     *
     * [next] picks which of the two positions the single-track menu already
     * offers it lands in — straight after the current track, or behind
     * everything else the user queued but still ahead of AutoPlay (see
     * [addToQueue]). The list keeps its own running order either way: this
     * *adds* a release, it doesn't start one, so [QueueShuffle] has no say here.
     *
     * There is usually nothing on screen to show for it — the queue panel is
     * shut, the current track carries on — so the count is said out loud, the
     * same way a batch download is.
     */
    val queueSongs: (List<Song>, Boolean) -> Unit = { songs, next ->
        if (songs.isNotEmpty()) {
            scope.launch {
                val c = controller
                if (c == null || c.mediaItemCount == 0) {
                    // Nothing to queue behind. "Add to queue" on a silent
                    // player can only mean start here — and adding without
                    // preparing would leave the list sitting in a player that
                    // never gets round to it.
                    play(songs, 0)
                } else {
                    val toAdd = songs
                    val timeline = player.queue.takeIf { q -> q.size == c.mediaItemCount }
                        ?: (0 until c.mediaItemCount).map { idx -> c.getMediaItemAt(idx).toSong() }
                    val at = QueueCoordinator.findUserQueueInsertionIndex(
                        timeline = timeline,
                        currentIndex = c.currentMediaItemIndex,
                        isNext = next,
                    )
                    val current = c.currentMediaItem?.toSong()
                    c.addMediaItems(
                        at,
                        toAdd.map {
                            it.copy(
                                radioName = current?.radioName,
                                playbackSource = current?.playbackSource ?: queueLabel,
                                playbackSourceType = current?.playbackSourceType
                                    ?: PlaybackSourceType.QUEUE,
                                playbackSourceId = current?.playbackSourceId,
                            ).asQueueEntry(QueueTier.USER_QUEUE).toMediaItem()
                        },
                    )
                    val message = resources.getQuantityString(
                        if (next) R.plurals.songs_will_play_next else R.plurals.songs_added_to_queue,
                        toAdd.size,
                        toAdd.size,
                    )
                    showQueueNotice(message)
                }
            }
        }
    }
    val addSongsToQueue: (List<Song>) -> Unit = { songs -> queueSongs(songs, false) }
    val playSongsNext: (List<Song>) -> Unit = { songs -> queueSongs(songs, true) }

    // ---- Links from outside the app ----

    /**
     * A YouTube Music link tapped elsewhere on the device, a link shared into
     * BitChord, or "play something" said to the assistant — see [MusicLink].
     *
     * Keyed on the controller as well as the request, because a link is as
     * often as not what cold-starts the app: the session it has to play into is
     * still connecting the first time this runs, and returning empty-handed
     * without spending the request is what lets the second run serve it.
     */
    val linkRequest by MusicLink.pending.collectAsStateWithLifecycle()
    LaunchedEffect(linkRequest, controller) {
        val request = linkRequest ?: return@LaunchedEffect
        // Nothing here can be served without somewhere to play it — even the
        // branches that only push a page are a beat away from a tap on one of
        // its rows, and half-serving a request would spend it.
        val session = controller ?: return@LaunchedEffect
        when (request) {
            is LinkRequest.Track -> {
                Toast.makeText(
                    context,
                    resources.getString(R.string.couldnt_open_link),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            is LinkRequest.Page -> {
                dismissPlayer()
                viewModel.openDetail(request.browseId, title = "")
            }
            is LinkRequest.Search -> {
                dismissPlayer()
                navigator.clear()
                selectedTab = TAB_SEARCH
                viewModel.searchFor(request.query)
                if (request.play) {
                    scope.launch {
                        val match = viewModel.resolvePlayFromSearch(request.query)
                        if (match != null && match.first.isNotEmpty()) {
                            playFrom(
                                match.first,
                                0,
                                QueueSource(match.second, PlaybackSourceType.SEARCH, request.query),
                            )
                        }
                    }
                }
            }
            // "Play music", nothing named. The playback service restores its
            // bounded queue before the controller connects, so this resumes
            // both a live session and one recovered after process death.
            LinkRequest.Resume -> if (session.mediaItemCount > 0) session.play()
            // A file from a file manager. The read grant that came with the
            // intent lasts as long as this task; a persistable one, when the
            // sender offered it, keeps the track playable after a restart.
            is LinkRequest.LocalFile -> {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        request.uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val song = LocalMediaRepository.songFromUri(context, request.uri)
                playFrom(
                    listOf(song),
                    0,
                    QueueSource(openedFileLabel, PlaybackSourceType.SHARED_LINK, song.localUri),
                )
                showNowPlaying = true
            }
        }
        MusicLink.handled()
    }

    // ---- Album / playlist menu ----

    /**
     * Holding an album or playlist card, wherever one is drawn.
     *
     * Artists are left out. An artist page is a selection of their work rather
     * than a running order, and "add Radiohead to the queue" has no answer that
     * isn't a guess — so holding an artist card does nothing, as it did before.
     */
    val onBrowseLongPress: (ShelfItem) -> Unit = { item ->
        val id = item.browseId
        val type = id?.let { viewModel.browseTypeOf(it) }
        if (id != null && type != BrowseType.ARTIST) {
            openBrowseMenu(
                BrowseTarget(
                    browseId = id,
                    title = item.title,
                    subtitle = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    type = type ?: BrowseType.OTHER,
                ),
            )
        }
    }

    val shelfSong: (ShelfItem) -> Song? = { item ->
        item.videoId?.let { videoId ->
            viewModel.resolveSong(
                Song(
                    videoId = videoId,
                    title = item.title,
                    artist = item.subtitle,
                    thumbnailUrl = item.thumbnailUrl,
                    isVideo = item.isVideo,
                ),
            )
        }
    }

    /**
     * Holding a card on a feed whose shelves mix tracks with collections —
     * Quick picks and Recently played are songs, Listen again is either.
     *
     * [onBrowseLongPress] alone answered only half of them: a track card
     * carries a videoId and no browse id, so holding one fell through its
     * null check and nothing opened. Dispatched on the same test as the tap
     * below, so a card that plays a song offers the track menu and a card that
     * opens a page offers the album / playlist one.
     */
    val onShelfLongPress: (ShelfItem) -> Unit = { item ->
        val song = shelfSong(item)
        if (song != null) openSongMenu(song) else onBrowseLongPress(item)
    }

    /**
     * Hands [action] the target's whole track list.
     *
     * A card has no tracks behind it — its page was never opened — so the
     * listing is fetched first, all of it, and the menu that asked has already
     * closed by the time it lands. A release page's overflow passes the rows it
     * is already showing and this is immediate.
     *
     * Album rows arrive with no album name of their own, the same way they do on
     * the page (see `withAlbum` below), so the title is stamped on here too —
     * otherwise a track queued from an album card reaches the player and the
     * download folder with nothing to file it under.
     */
    val withBrowseSongs: (BrowseTarget, (List<Song>) -> Unit) -> Unit = { target, action ->
        val stamp: (List<Song>) -> Unit = { songs ->
            action(
                songs.map { song ->
                    song.copy(
                        albumName = if (target.type == BrowseType.ALBUM) {
                            song.albumName ?: target.title
                        } else {
                            song.albumName
                        },
                        playbackSource = target.title,
                        playbackSourceType = PlaybackSourceType.BROWSE,
                        playbackSourceId = target.browseId,
                    )
                },
            )
        }
        when {
            target.songs.isNotEmpty() -> stamp(target.songs)
            target.browseId == null ->
                Toast.makeText(context, resources.getString(R.string.no_tracks_here), Toast.LENGTH_SHORT).show()
            else -> viewModel.collectSongs(target.browseId, target.thumbnailUrl) { result ->
                result.fold(
                    onSuccess = stamp,
                    onFailure = {
                        val message = it.message ?: resources.getString(R.string.couldnt_load_tracks)
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    var hasStoragePermission by remember { mutableStateOf(LocalMediaRepository.hasStoragePermission(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = LocalMediaRepository.hasStoragePermission(context)
                if (granted != hasStoragePermission) {
                    hasStoragePermission = granted
                    if (granted) viewModel.loadLibrarySongs()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasStoragePermission = granted
        if (granted) {
            viewModel.reloadLocalDetail("local:all")
            viewModel.loadLibrarySongs()
        } else {
            Toast.makeText(context, resources.getString(R.string.storage_required_read), Toast.LENGTH_SHORT).show()
        }
    }
    val openAudioFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
                val song = LocalMediaRepository.songFromUri(context, uri)
                playFrom(
                    listOf(song),
                    0,
                    QueueSource(openedFileLabel, PlaybackSourceType.SHARED_LINK, song.localUri),
                )
                showNowPlaying = true
            }
        }
    }
    var pendingArtistPictureName by remember { mutableStateOf<String?>(null) }
    val pickArtistPictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val artistName = pendingArtistPictureName
        pendingArtistPictureName = null
        if (uri != null && !artistName.isNullOrBlank()) {
            viewModel.setCustomArtistPicture(artistName, uri)
        }
    }
    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    // Shared by the Library tab itself and by a shelf's "Show all" page, so a
    // card opens the same way from either.
    val onLibraryItemClick: (ShelfItem) -> Unit = { item ->
        item.browseId?.let { id ->
            if (id == "local:all" && !LocalMediaRepository.hasStoragePermission(context)) {
                mediaPermissionLauncher.launch(mediaPermission)
            }
            viewModel.openDetail(
                browseId = id,
                title = item.title,
                subtitle = item.subtitle,
                thumbnailUrl = item.thumbnailUrl,
            )
        }
    }

    val performQueueBulkAction: suspend (List<Song>, QueueBulkAction) -> Boolean = { songs, action ->
        try {
            when (action) {
                QueueBulkAction.PLAYLIST -> if (queuePlaylistSongs != null) false else {
                    val completion = CompletableDeferred<Boolean>()
                    queuePlaylistCompletion = completion
                    queuePlaylistSongs = songs
                    try {
                        completion.await()
                    } finally {
                        if (queuePlaylistCompletion === completion) {
                            queuePlaylistCompletion = null
                            queuePlaylistSongs = null
                        }
                    }
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(context, R.string.failed, Toast.LENGTH_SHORT).show()
            false
        }
    }

    // Content padding leaves room for the frosted bar above and the tab bar
    // (plus mini player) below, so nothing is ever trapped under the glass.
    //
    // The top is measured off the bar rather than guessed at: the bar is pinned
    // under the status bar inset, and that inset varies by device and by window,
    // so a fixed number only ever lines up on the one device it was picked on.
    // See [topBarContentPadding].
    val settingsOpen = !settingsPartition.isOpen && (route?.isSettingsSheetContentRoute() == true)
    val listPadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = if (player.song != null) 210.dp else 140.dp,
    )
    val settingsBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp
    val settingsPadding = PaddingValues(
        top = topBarHeight() + 6.dp,
        bottom = settingsBottomPadding,
    )
    val routePadding = PaddingValues(
        top = topBarContentPadding(),
        bottom = if (settingsOpen) settingsBottomPadding else listPadding.calculateBottomPadding(),
    )

    // What colour the page currently under the bars is. The fades either end
    // of the screen are flat colour wherever their blur has least to say, so
    // handing them the theme's background puts a black band on a page that is
    // washed in an artwork's colour instead. Off a detail page this resolves
    // to the theme's background anyway, which is exactly right there.
    //
    // An artist page is coloured from Apple's art when it has some, so this has
    // to read the same source the page does or the bars stay the YouTube photo's
    // colour while the page beneath them has moved on.
    val detailPalette = rememberArtworkPalette(imageUrl = topDetail?.thumbnailUrl)

    // One set of numbers for the cards, the page, the stories and the shared
    // picture, so they cannot disagree. Read while any of them is on screen —
    // which includes the Library tab, since the cards live at the top of it.
    // See [rememberReplayState].
    val replayOpen = route == AppRoute.Replay || replayStory != null || showReplayShare ||
        (selectedTab == TAB_LIBRARY && detail == null && route == null)
    val replayPageOpen = replayEntryId != null || replayStory != null || showReplayShare
    val (replay, setReplayPeriod) = rememberReplayState(replayOpen, replayPageOpen)
    // The year the Home button offers. Read only while Home or the story is up.
    val replayYear = dev.heyshaquib.melodrift.ui.replay.year.rememberReplayYear(
        active = selectedTab == TAB_HOME || yearStoryOpen,
    )
    val replayYearDescription = replayYear?.let {
        stringResource(R.string.replay_year_open, it.year.toString())
    }
    val replayYearBadge = remember(replayYear, replayYearDescription) {
        replayYear?.let { year ->
            dev.heyshaquib.melodrift.ui.screens.ReplayYearBadge(
                year = year.year,
                artworkUrl = year.data.summary.songs.firstOrNull()?.song?.thumbnailUrl,
                contentDescription = replayYearDescription.orEmpty(),
                onOpen = { yearStoryOpen = true },
            )
        }
    }
    // The story has its own soundtrack: whatever was playing stops for it, and
    // stays stopped after, rather than coming back in under the last card.
    LaunchedEffect(yearStoryOpen) { if (yearStoryOpen) controller?.pause() }
    val replayCards = remember(replay.summary) {
        replay.summary?.takeUnless { it.isEmpty }?.cards(context).orEmpty()
    }

    // ---- The track in the player ----
    // Whatever started this track knew its title and its artwork, but rarely
    // which album or artist page it belongs to. Fill that in while the player
    // is actually up — when the sheet is raised, so playing an album from the
    // mini player still costs nothing.
    val playerSong = player.song

    // The player's whole parameter list, kept apart from the sheet that
    // mounts it so the sheet's own setup reads on its own.
    val nowPlaying: @Composable (Song) -> Unit = { song ->
        NowPlayingScreen(
            song = song,
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            menuOpen = { songActions != null && menuFromPlayer && songMenuOrigin == null },
            isPlaying = player.isPlaying,
            isLoading = playPauseBusy,
            position = player.position,
            durationMs = player.durationMs,
            audioVersionSwitching = false,
            qualityUpgraded = false,
            onPlayPause = {
                togglePlayPause()
            },
            onNext = { controller?.seekToNextMediaItem() },
            onPrevious = { controller?.seekToPrevious() },
            previousRestarts = {
                controller?.let {
                    it.currentPosition > it.maxSeekToPreviousPosition || !it.hasPreviousMediaItem()
                } ?: true
            },
            currentPlaybackSong = { controller?.currentMediaItem?.toSong() },
            onSeekFraction = { fraction ->
                controller?.let { player ->
                    // Read at the moment of the seek, not from the
                    // polled snapshot the screen draws with: a track
                    // change updates the current item before it updates
                    // the duration, so a fraction dropped seconds after
                    // a transition would otherwise be scaled by the
                    // previous song's length.
                    val duration = player.duration
                    if (duration > 0) {
                        player.seekTo(
                            (fraction * duration).toLong()
                                .coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L)),
                        )
                    }
                }
            },
            onSeek = { target ->
                controller?.let { player ->
                    // Clamped here rather than at each caller because
                    // not every caller can clamp. The scrubber's target
                    // is a fraction of the duration and cannot overrun,
                    // but a tapped lyric line seeks to a timestamp from
                    // whichever transcription matched on title, artist
                    // and duration — and a match against a slightly
                    // longer master puts every line late, so a tap near
                    // the end asks for a position past the end of this
                    // stream. Media3 answers that by clamping to the
                    // final millisecond, which ends the track and starts
                    // the next one: tapping the last line of a song
                    // skipped it.
                    val duration = player.duration
                    player.seekTo(
                        if (duration > 0) {
                            target.coerceIn(0L, (duration - SEEK_END_GUARD_MS).coerceAtLeast(0L))
                        } else {
                            target.coerceAtLeast(0L)
                        },
                    )
                }
            },
            queue = player.queue,
            queueIndex = player.queueIndex,
            hasPrevious = player.hasPrevious,
            hasNext = player.hasNext,
            repeatMode = player.repeatMode,
            queueRepeatMode = player.queueRepeatMode,
            queuePresentationPending = player.queuePresentationPending,
            shuffleEnabled = shuffleEnabled,
            autoplayEnabled = autoplayEnabled,
            likeStatus = likeStatusOf(song),
            onToggleLike = { toggleLikeOf(song) },
            // The service owns both the queue and the Shuffle state. Keeping
            // the toggle on that side prevents the UI from changing the icon
            // before its asynchronous reorder command has actually landed.
            onToggleShuffle = { controller?.toggleShuffle() },
            onCycleRepeat = {
                controller?.let {
                    val next = when (it.repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    // Persist the new repeat mode so it survives app restarts.
                    AppSettings.setRepeatMode(next)
                    // Nothing else to do here: PlaybackService watches the
                    // repeat mode itself and takes AutoPlay's tracks out of
                    // the queue for the duration of repeat-all — and, unlike
                    // this screen, is still around to put them back when the
                    // loop ends.
                    it.repeatMode = next
                }
            },
            onToggleAutoplay = {
                // PlaybackService owns the setting and queue extension so
                // this path and the notification use exactly one loader.
                controller?.toggleAutoplay()
            },
            queueAutoMixControl = { pillModifier ->
                val autoMix by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
                val bitPerfectReady by BitPerfectOutput.ready.collectAsStateWithLifecycle()
                QueueAutoMixPill(
                    checked = autoMix,
                    enabled = !bitPerfectReady,
                    onToggle = {
                        if (!BitPerfectOutput.ready.value) {
                            AppSettings.setSmartFadeEnabled(!AppSettings.smartFadeEnabled.value)
                        }
                    },
                    modifier = pillModifier,
                )
            },
            onJumpTo = { index ->
                controller?.let { c ->
                    // The session applies the jump plan to its own player (see
                    // its seekTo override); editing the queue from here would
                    // round-trip every item through the controller and lose
                    // their bounded-window metadata.
                    val historySong = player.queue.getOrNull(index)
                        ?.takeIf { index < c.currentMediaItemIndex }
                    if (historySong == null) {
                        c.seekTo(index, 0L)
                        c.play()
                    } else {
                        // A history row plays again at the playhead, so what was
                        // played after it stays history rather than coming back
                        // as upcoming. The seek is the service's fallback.
                        scope.launch {
                            if (!c.replayFromHistory(index, historySong)) c.seekTo(index, 0L)
                            c.play()
                        }
                    }
                }
            },
            onRemoveFromQueue = { index ->
                val queueSong = player.queue.getOrNull(index)
                val c = controller
                if (c != null && queueSong != null) scope.launch { c.removeQueueItemWithUndo(index, queueSong) }
            },
            onQueueSwipeToQueue = { index, queueSong -> controller?.moveQueueEntryToUser(index, queueSong) ?: false },
            onQueueBulkAction = performQueueBulkAction,
            onQueueRemoveEntries = { entries ->
                controller?.removeQueueEntriesWithUndo(entries)
                Unit
            },
            onQueueAddAllToPlaylist = { songs ->
                scope.launch { performQueueBulkAction(songs, QueueBulkAction.PLAYLIST) }
            },
            queueUndoNotice = { queueHaze ->
                QueueActionNoticeHost(
                    notice = queueUndoNotice,
                    hazeState = queueHaze,
                    modifier = Modifier.navigationBarsPadding(),
                    actionLabel = stringResource(R.string.queue_undo_action),
                    onAction = {
                        val token = queueUndo?.token
                        val c = controller
                        if (c != null && token != null) scope.launch { c.undoQueueEdit(token) }
                    },
                )
            },
            onMoveInQueue = { from, to -> controller?.moveMediaItem(from, to) },
            onQueueSongMenu = { _, queueSong ->
                menuFromQueue = true
                menuFromPlayer = true
                songMenuOrigin = LongPressOrigin.consume()
                val anchored = MenuAnchor.consumeAnchored()
                songMenuAnchor = anchored?.bounds
                songMenuAnchorId = anchored?.id ?: 0L
                songActions = queueSong
                if (!AppSettings.reduceDynamicBlur.value) playerBackdrop.capture()
            },
            // The enriched copy, not player.song — otherwise the menu
            // hides the album and artist rows even once their browse
            // ids have been resolved.
            onOpenMenu = {
                menuFromQueue = false
                menuFromPlayer = true
                songMenuOrigin = null
                val anchored = MenuAnchor.consumeAnchored()
                songMenuAnchor = anchored?.bounds
                songMenuAnchorId = anchored?.id ?: 0L
                songActions = song
                // Taken on the frame the menu opens on, which is long anyway,
                // rather than on one of its spring's.
                if (!AppSettings.reduceDynamicBlur.value) playerBackdrop.capture()
            },
            // Pushed over whatever page is under the player, so back from it
            // returns there.
            onOpenAlbum = { id ->
                dismissPlayer()
                viewModel.openDetail(
                    id,
                    song.albumName ?: song.title,
                    song.artist,
                    song.thumbnailUrl,
                    BrowseType.ALBUM,
                )
            },
            // A credit with a channel id opens that channel straight away.
            // YouTube does not give one to every credited artist - on a two-artist
            // track it linked only the first, and neither the byline nor the
            // album header had the second - so the rest go by name, through a
            // lookup that opens a page only when the answer is that name
            // exactly. Otherwise nothing opens, which beats opening a stranger.
            //
            // No artwork: this track's cover isn't the artist's
            // picture, and the page fills its own in once loaded.
            onOpenArtist = { id, name ->
                dismissPlayer()
                if (id != null) {
                    viewModel.openDetail(
                        id,
                        name,
                        resources.getString(R.string.artist),
                        null,
                        BrowseType.ARTIST,
                    )
                } else {
                    Toast.makeText(
                        context,
                        resources.getString(R.string.couldnt_find, name),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            },
            onOpenPlaybackSource = openSource@{
                val sourceType = song.playbackSourceType ?: PlaybackSourceType.QUEUE
                val sourceTitle = song.playbackSource
                    ?: song.albumName
                    ?: queueLabel
                val sourceId = song.playbackSourceId

                // A context link is navigation, not another page stacked over
                // Now Playing. Clear the current route before restoring it.
                dismissPlayer()
                navigator.clear()

                when (sourceType) {
                    PlaybackSourceType.BROWSE -> {
                        val id = sourceId ?: return@openSource
                        viewModel.openDetail(id, sourceTitle)
                    }
                    PlaybackSourceType.HOME -> {
                        selectedTab = TAB_HOME
                    }
                    PlaybackSourceType.SEARCH -> {
                        selectedTab = TAB_SEARCH
                    }
                    PlaybackSourceType.HISTORY -> {
                        navigator.push(AppRoute.History)
                        viewModel.loadHistory()
                    }
                    PlaybackSourceType.REPLAY -> {
                        replayLandingPage = ReplayStoryPage.INTRO
                        navigator.push(AppRoute.Replay)
                    }
                    PlaybackSourceType.EXPLORE -> selectedTab = TAB_HOME
                    PlaybackSourceType.SHARED_LINK -> Unit
                    // Handled inside NowPlayingScreen by opening its queue.
                    PlaybackSourceType.QUEUE -> Unit
                }
            },
            lyrics = lyrics,
            lyricsSource = lyricsSource,
            lyricsProviderStates = lyricsProviderStates,
            onSelectLyricsProvider = viewModel::selectLyricsProvider,
            lyricsUnavailable = lyricsChecked && lyrics.isNullOrEmpty(),
            lyricsOffsetOpen = showLyricsOffset,
            onDismissLyricsOffset = { showLyricsOffset = false },
            hasImportedLyrics = hasImportedLyrics,
            onImportLyricsFile = {
                val trackKey = song.localUri ?: song.videoId
                pendingLyricsImportTrackKey = trackKey
                lyricsImportLauncher.launch(arrayOf("*/*"))
            },
            onClearImportedLyrics = {
                val trackKey = song.localUri ?: song.videoId
                viewModel.clearImportedLyricsForTrack(trackKey)
            },
            onClearQueue = {
                // Keep what's playing and context/autoplay; drop user-queued tracks.
                controller?.let { c ->
                    scope.launch { c.clearUserQueueWithUndo() }
                }
            },
        )
    }

    // One step back, from anywhere: the page on top of the stack, then any tab
    // other than Home back to Home. Only Home itself hands back to the system.
    val canGoBack = !settingsPartition.isOpen &&
        (navigator.entries.isNotEmpty() || detailStack.isNotEmpty() || selectedTab != TAB_HOME)
    val goBack: () -> Unit = {
        if (navigator.visibleRoute() == AppRoute.ProfileEdit && profileEditCloseHandler != null) {
            profileEditCloseHandler?.invoke()
        } else if (!navigator.pop()) {
            selectedTab = TAB_HOME
        }
    }

    val renderSettingsFamilyRoute: @Composable (AppRoute, PaddingValues, Boolean) -> Unit = { targetRoute, padding, darkThemeWrap ->
        SettingsFamilyRouteContent(
            route = targetRoute,
            contentPadding = padding,
            darkOverlayTheme = darkThemeWrap,
            profile = profile,
            profileSnapshot = profileSnapshot,
            profileLoading = profileLoading,
            profileListState = profileListState,
            windowWidth = windowWidth,
            playerSong = player.song,
            isPlaying = player.isPlaying,
            playbackPosition = player.position,
            playbackDurationMs = player.durationMs,
            onOpenSection = { navigator.push(AppRoute.SettingsSection(it)) },
            onOpenChoice = { navigator.push(AppRoute.SettingsChoice(it)) },
            onOpenProfile = { navigator.push(AppRoute.Profile) },
            onEditProfile = { navigator.push(AppRoute.ProfileEdit) },
            onOpenEqualizer = { navigator.push(AppRoute.Equalizer) },
            onOpenEqualizerPresets = { navigator.push(AppRoute.EqualizerPresets) },
            onOpenReplay = {
                replayLandingPage = ReplayStoryPage.INTRO
                navigator.push(AppRoute.Replay)
            },
            onShareProfile = { showProfileShare = true },
            onOpenAbout = { navigator.push(AppRoute.SettingsAbout) },
            onAppLanguage = { showAppLanguage = true },
            onLyricsSources = { showLyricsSources = true },
            onTranslationLanguage = { showTranslationLanguage = true },
            onOpenLibrefmLogin = { showLibrefmLogin = true },
            onOpenLibrefmEndpoint = { showLibrefmEndpoint = true },
            onOpenListenBrainzLogin = { showListenBrainzToken = true },
            onCustomizeHome = { showHomeLayoutEditor = true },
            onConfirmBitPerfect = { confirmBitPerfect = it },
            onConfirmFixedVolume = { confirmFixedVolume = true },
            onOpenArtist = { id, name, art ->
                openByName(
                    browseId = id ?: LocalGroups.artistPageId("local:all", name),
                    name = name,
                    subtitle = null,
                    type = BrowseType.ARTIST,
                    artwork = art,
                )
            },
            onOpenAlbum = { id, title, artist, art ->
                openByName(
                    browseId = id ?: LocalGroups.albumPageId("local:all", title),
                    name = title,
                    subtitle = artist.takeIf { it.isNotBlank() },
                    type = BrowseType.ALBUM,
                    artwork = art,
                )
            },
            onPlayTrack = { track: dev.heyshaquib.melodrift.data.profile.ProfileTrackStat ->
                val song = dev.heyshaquib.melodrift.data.localdb.LocalIndexStore.resolveSong(track.trackKey)
                    ?: run {
                        val localUri = track.trackKey.takeIf {
                            it.startsWith("content://") || it.startsWith("file://")
                        }
                        val localArtists = if (localUri != null) {
                            dev.heyshaquib.melodrift.data.LocalGroups.artistRefs(track.artist)
                        } else {
                            emptyList()
                        }
                        Song(
                            videoId = track.trackKey,
                            title = track.title,
                            artist = track.artist,
                            thumbnailUrl = track.artworkUrl,
                            artistId = track.artistId ?: localArtists.firstOrNull()?.browseId,
                            artists = localArtists,
                            albumId = track.albumId,
                            albumName = track.album,
                            localUri = localUri,
                        )
                    }
                playRadio(
                    song,
                    QueueSource(
                        title = resources.getString(R.string.profile_title),
                        type = PlaybackSourceType.BROWSE,
                    ),
                )
            },
            onRescanLocalMusic = {
                viewModel.loadLibrarySongs()
                viewModel.loadHome(showRefresh = true)
            },
            onPopRoute = { navigator.pop() },
            onRegisterProfileEditCloseHandler = { profileEditCloseHandler = it },
        )
    }

    val underlayController = remember { OverlayUnderlayController() }
    val reduceMotion = rememberReduceMotion()
    CompositionLocalProvider(LocalOverlayUnderlayController provides underlayController) {
    val themeBackground = MaterialTheme.colorScheme.background
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    if (underlayController.liveDepthProgress() > 0.001f) Color.Black else themeBackground,
                )
            }
            // Nothing of the page under a portrait player that is fully up:
            // that player is its own window, opaque from edge to edge, and
            // this one drawing on behind it — the page, the glass bar and the
            // blurs that sample it, a now-playing row's bars — is GPU time
            // taken from the player on every frame for nothing anyone can see.
            // The same test the player's own dim skips itself on. Composition
            // and layout carry on, so the page is current the moment the
            // player starts to come down and this draws again.
            .drawWithContent {
                if (!coveredByPlayer) drawContent()
            },
    ) {
        // A pushed page replaces the tab content but leaves the tab bar and
        // mini player in place.
        //
        // Back handlers answer newest-registered first, so the order below is
        // the order of precedence, lowest first: the page stack, then what is
        // drawn over a page, then the alerts drawn over everything. Each sheet
        // and dialog further down registers its own handler as it opens, and
        // so outranks all of these while it is up.
        val settingsStartIdx = if (settingsPartition.isOpen) {
            navEntriesSnapshot.indexOfLast { it.route == AppRoute.Settings }
        } else {
            -1
        }
        val mainNavEntries = if (settingsStartIdx >= 0) {
            navEntriesSnapshot.subList(0, settingsStartIdx).toList()
        } else {
            navEntriesSnapshot
        }
        val mainNavDetailCount = if (settingsStartIdx >= 0) {
            navEntriesSnapshot[settingsStartIdx].detailDepth.coerceIn(0, detailStack.size)
        } else {
            detailStack.size
        }
        val mainNavStack = remember(
            selectedTab,
            mainNavEntries,
            detailStack.take(mainNavDetailCount).map { it.browseId },
        ) {
            buildMainNavDestinations(
                selectedTab = selectedTab,
                entries = mainNavEntries,
                detailIds = detailStack.take(mainNavDetailCount).map { it.browseId },
            )
        }

        var prevMainNavStack by remember { mutableStateOf<List<AppDestination>>(emptyList()) }
        var closingRetainedDests by remember { mutableStateOf<List<AppDestination>>(emptyList()) }

        val prevDestKeys = remember(prevMainNavStack) { prevMainNavStack.mapTo(HashSet(prevMainNavStack.size)) { it.key } }
        val liveDestKeys = mainNavStack.mapTo(HashSet(mainNavStack.size)) { it.key }
        if (prevDestKeys.isNotEmpty() && prevDestKeys != liveDestKeys) {
            val popped = prevMainNavStack.filter { it.key !in liveDestKeys }
            if (popped.isNotEmpty()) {
                closingRetainedDests = (closingRetainedDests + popped).distinctBy { it.key }
            }
        }
        SideEffect {
            prevMainNavStack = mainNavStack
        }

        val zoomOriginCache = remember { HashMap<String, CardZoomAnchor?>() }
        val keepZoomKeys = HashSet<String>(liveDestKeys.size + closingRetainedDests.size + 1).apply {
            addAll(liveDestKeys)
            closingRetainedDests.forEach { add(it.key) }
        }
        zoomOriginCache.keys.retainAll(keepZoomKeys)
        for (dest in mainNavStack) {
            if (dest is AppDestination.Release && (dest.key !in zoomOriginCache || dest.key !in prevDestKeys)) {
                zoomOriginCache[dest.key] = CardZoomOrigin.consumeTap(dest.browseId)
            }
        }

        var navVisualDest by remember { mutableStateOf<AppDestination?>(null) }
        val closingDetailCache = remember { HashMap<String, DetailPage>() }
        for (p in detailStack) {
            closingDetailCache[p.browseId] = p
        }
        val keepClosingIds = HashSet<String>(detailStack.size + closingRetainedDests.size + 2).apply {
            detailStack.forEach { add(it.browseId) }
            closingRetainedDests.filterIsInstance<AppDestination.Release>().forEach { add(it.browseId) }
            (navVisualDest as? AppDestination.Release)?.let { add(it.browseId) }
        }
        closingDetailCache.keys.retainAll(keepClosingIds)

        BackHandler(enabled = canGoBack && mainNavStack.size <= 1, onBack = goBack)
        // Replay's stories and its share sheet are drawn over everything, and
        // unwind in the order they were opened. Only while there is a summary
        // to draw them from — otherwise back would spend a step closing
        // something that never appeared.
        val replayDrawable = replay.summary?.isEmpty == false
        BackHandler(enabled = replayDrawable && replayStory != null && !showReplayShare) { replayStory = null }
        BackHandler(enabled = replayDrawable && showReplayShare) { showReplayShare = false }
        BackHandler(enabled = showProfileShare) { showProfileShare = false }

        // On a tablet the page and the player stand side by side rather than
        // one over the other: everything a phone stacks in a single column —
        // the feed, the frosted bars, the tab row — becomes the left half of
        // a row, and the player is the right. Off a tablet the row has the
        // one child it always had and changes nothing.
        //
        // Everything a page's menu floats over, and so what [pageBackdrop]
        // takes its still of; the menus themselves are drawn outside it. On the
        // window's background, which the pages don't paint: see `paintBackdrop`.
        OverlayUnderlayContainer(
            controller = underlayController,
            reduceMotion = reduceMotion,
            modifier = Modifier.fillMaxSize(),
        ) {
        CompositionLocalProvider(
            LocalPlayingBarsMotion provides (artworkMotion && !underlayController.pauseBars),
        ) {
        // When SettingsSheetHost is raised above the underlay, the underlay stack
        // continues showing the page underneath Settings (preserving its chrome & bottom bars).
        // Outside Settings, synchronize chrome/top bar to CupertinoSlideNavHost's live visual top.
        val activeBarDest = if (!settingsPartition.isOpen) {
            navVisualDest ?: mainNavStack.lastOrNull()
        } else {
            null
        }
        val visibleEntry = if (settingsPartition.isOpen) {
            underlayEntry
        } else {
            (activeBarDest as? AppDestination.Route)?.entry
        }
        val route = if (settingsPartition.isOpen) underlayRoute else visibleEntry?.route
        val detail = if (settingsPartition.isOpen) {
            underlayDetail
        } else {
            (activeBarDest as? AppDestination.Release)?.let { rel ->
                detailStack.lastOrNull { it.browseId == rel.browseId } ?: closingDetailCache[rel.browseId]
            }
        }
        val isLocalDetail = detail?.browseId.isDeviceFolder()
        val isReleaseDetail = detail != null && !isLocalDetail && detail.type != BrowseType.ARTIST
        val detailActiveShelf = if (settingsPartition.isOpen) {
            (route as? AppRoute.ArtistShelf)?.shelf
        } else {
            (topEntry?.route as? AppRoute.ArtistShelf)?.shelf
        }
        Row(
            Modifier
                .fillMaxSize()
                .snapshotBackdropSource(pageBackdrop, floor = MaterialTheme.colorScheme.background),
        ) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                CupertinoSlideNavHost(
                    stack = mainNavStack,
                    itemKey = { it.key },
                    transitionKindBetween = { under, top ->
                        fun AppDestination.isArtistShelf() =
                            (this as? AppDestination.Route)?.entry?.route is AppRoute.ArtistShelf
                        val tabSwap = under is AppDestination.Tab && top is AppDestination.Tab
                        val artistShelfSwap = top.isArtistShelf() || under.isArtistShelf()
                        when {
                            tabSwap || artistShelfSwap -> CupertinoTransitionKind.INSTANT
                            top is AppDestination.Release && zoomOriginCache[top.key] != null ->
                                CupertinoTransitionKind.CARD_ZOOM
                            else -> CupertinoTransitionKind.HORIZONTAL
                        }
                    },
                    resolveZoomAnchor = { dest, isPop ->
                        val release = dest as? AppDestination.Release
                        val cached = release?.let { zoomOriginCache[it.key] }
                        if (release != null && isPop) {
                            CardZoomOrigin.resolveReturnTarget(release.browseId, fallback = cached)
                        } else {
                            cached
                        }
                    },
                    canInteractivePop = { dest ->
                        !settingsPartition.isOpen &&
                            (dest as? AppDestination.Route)?.entry?.route != AppRoute.ProfileEdit
                    },
                    canBackPop = !settingsPartition.isOpen,
                    underlayPauseKey = "main_nav_slide",
                    onBackAttempt = goBack,
                    onVisualTopChanged = { navVisualDest = it },
                    onTransitionActiveChanged = { active ->
                        if (!active) closingRetainedDests = emptyList()
                    },
                    pageBackground = { dest ->
                        val rel = dest as? AppDestination.Release
                        val pageObj = rel?.let { r ->
                            detailStack.lastOrNull { it.browseId == r.browseId } ?: closingDetailCache[r.browseId]
                        }
                        if (pageObj != null) {
                            val pal = rememberArtworkPalette(imageUrl = pageObj.thumbnailUrl)
                            if (pageObj.type == BrowseType.ARTIST) pal.wash else pal.background
                        } else {
                            MaterialTheme.colorScheme.background
                        }
                    },
                    modifier = Modifier
                        .hazeSource(hazeState)
                        .then(
                            if (glassActive) {
                                Modifier
                                    .then(
                                        if (glassSamplesBackdrop) {
                                            Modifier.layerBackdrop(appBackdrop)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(if (!settingsOpen) Modifier.nestedScroll(navBarScroll) else Modifier)
                            } else {
                                Modifier
                            },
                        ),
                ) { destination ->
                    // Every branch below reads `destination` rather than the
                    // stack that produced it. The two are the same thing only
                    // for the page being entered: the one on its way out is
                    // still composed, and asking it what is on top *now* has it
                    // redraw itself as its own replacement — which then fades
                    // out from under the identical copy fading in behind it.
                    val key = destination.key
                    val pageEntry = (destination as? AppDestination.Route)?.entry
                    val pageEntryId = pageEntry?.id ?: -1L
                    val pageRoute = pageEntry?.route
                    val live = (destination as? AppDestination.Release)?.let { release ->
                        detailStack.lastOrNull { it.browseId == release.browseId }
                    }
                    // Held for the same reason, one step further on: a popped
                    // page is off the stack before it has finished animating
                    // out, so `live` goes null under it and it would spend its
                    // exit drawing whatever is underneath instead of itself.
                    // Per slot, since each is remembered against its own key.
                    val held = remember(key) { mutableStateOf(live) }
                    if (live != null) held.value = live
                    val page = held.value
                    // This state belongs to this AnimatedContent slot, not to
                    // whichever detail happens to be at the top of the stack
                    // while the slot is fading out.
                    val pageDetailListState = remember(key) {
                        detailListStates.getOrPut(key) { LazyListState() }
                    }
                    val pageContent: @Composable () -> Unit = {
                        if (pageRoute == AppRoute.History) {
                            HistoryScreen(
                                state = historyState,
                                listState = historyListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                onSongClick = { songs, index ->
                                    playFrom(songs, index, QueueSource(historyLabel, PlaybackSourceType.HISTORY))
                                },
                                onSongLongPress = { song ->
                                    menuFromHistory = true
                                    openSongMenu(song)
                                },
                                onSongSwipe = onSongSwipe,
                                contentPadding = listPadding,
                            )
                        } else if (pageRoute is AppRoute.LibraryShowAll) {
                            pageRoute.shelf.let { shelf ->
                                LibraryGridPage(
                                    shelf = shelf,
                                    gridState = libraryShowAllGridState,
                                    onItemClick = onLibraryItemClick,
                                    onItemLongPress = onBrowseLongPress,
                                    // Only the Playlists shelf can grow one — see
                                    // [PlaylistShelf].
                                    onNewPlaylist = if (shelf.title == PLAYLISTS_SHELF) {
                                        { creatingOfflinePlaylist = true }
                                    } else {
                                        null
                                    },
                                    contentPadding = listPadding,
                                )
                            }
                        } else if (pageRoute == AppRoute.LibraryPlaylists) {
                            val subListState = remember(pageEntryId) {
                                libraryCategoryListStates.getOrPut(pageEntryId) { LazyListState() }
                            }
                            LibraryPlaylistsScreen(
                                playlists = offlinePlaylists,
                                madeForYouItems = madeForYouItems,
                                pinnedPlaylists = pinnedPlaylists,
                                sort = playlistsSort,
                                showReplayInPlaylists = showReplayInPlaylists,
                                contentPadding = listPadding,
                                onOpenPlaylist = viewModel::openLocalGroup,
                                onLongPressPlaylist = { group ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl,
                                            type = BrowseType.PLAYLIST,
                                            songs = group.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                onOpenReplayMix = viewModel::openMadeForYouMix,
                                onLongPressReplayMix = { entry ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = entry.browseId,
                                            title = entry.title,
                                            subtitle = entry.subtitle,
                                            thumbnailUrl = null,
                                            type = BrowseType.PLAYLIST,
                                            songs = entry.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                listState = subListState,
                            )
                        } else if (pageRoute == AppRoute.LibraryArtists) {
                            val subListState = remember(pageEntryId) {
                                libraryCategoryListStates.getOrPut(pageEntryId) { LazyListState() }
                            }
                            LibraryArtistsScreen(
                                songs = librarySongs,
                                customPictures = artistPictures,
                                sort = artistsSort,
                                contentPadding = listPadding,
                                onOpenArtist = viewModel::openLocalGroup,
                                onLongPressArtist = { group ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = LocalArtistPictureStore.resolveArtwork(
                                                artistName = group.title,
                                                songs = group.songs,
                                                customMap = artistPictures,
                                            ),
                                            type = BrowseType.ARTIST,
                                            songs = group.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                listState = subListState,
                            )
                        } else if (pageRoute == AppRoute.LibraryAlbums) {
                            val subGridState = remember(pageEntryId) {
                                libraryAlbumGridStates.getOrPut(pageEntryId) { LazyGridState() }
                            }
                            val subListState = remember(pageEntryId) {
                                libraryCategoryListStates.getOrPut(pageEntryId) { LazyListState() }
                            }
                            LibraryAlbumsScreen(
                                songs = librarySongs,
                                yearsByKey = localYearsByKey,
                                sort = albumsSort,
                                viewType = albumsViewType,
                                contentPadding = listPadding,
                                onOpenAlbum = viewModel::openLocalGroup,
                                onLongPressAlbum = { group ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl
                                                ?: group.songs.firstNotNullOfOrNull { it.thumbnailUrl },
                                            type = BrowseType.ALBUM,
                                            songs = group.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                onPlaySongs = { albumSongs ->
                                    if (albumSongs.isNotEmpty()) {
                                        QueueShuffle.disableForNextQueue()
                                        playFrom(
                                            albumSongs,
                                            0,
                                            QueueSource(albumsLabel, PlaybackSourceType.BROWSE, "local:all"),
                                        )
                                    }
                                },
                                onShuffleSongs = { albumSongs ->
                                    if (albumSongs.isNotEmpty()) {
                                        QueueShuffle.enableForNextQueue()
                                        playFrom(
                                            albumSongs,
                                            albumSongs.indices.random(),
                                            QueueSource(albumsLabel, PlaybackSourceType.BROWSE, "local:all"),
                                        )
                                    }
                                },
                                gridState = subGridState,
                                listState = subListState,
                            )
                        } else if (pageRoute == AppRoute.LibrarySongs) {
                            val subListState = remember(pageEntryId) {
                                libraryCategoryListStates.getOrPut(pageEntryId) { LazyListState() }
                            }
                            LibrarySongsScreen(
                                songs = librarySongs,
                                likedUris = offlineLiked,
                                playsByKey = localPlayCountsByKey,
                                sort = songsSort,
                                favouritesOnly = songsFavouritesOnly,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                contentPadding = listPadding,
                                onSongClick = { songList, idx ->
                                    playFrom(
                                        songList,
                                        idx,
                                        QueueSource(songsLabel, PlaybackSourceType.BROWSE, "local:all"),
                                    )
                                },
                                onSongMenu = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                onPlayAll = { songList ->
                                    if (songList.isNotEmpty()) {
                                        QueueShuffle.disableForNextQueue()
                                        playFrom(
                                            songList,
                                            0,
                                            QueueSource(songsLabel, PlaybackSourceType.BROWSE, "local:all"),
                                        )
                                    }
                                },
                                onShuffleAll = { songList ->
                                    if (songList.isNotEmpty()) {
                                        QueueShuffle.enableForNextQueue()
                                        playFrom(
                                            songList,
                                            songList.indices.random(),
                                            QueueSource(songsLabel, PlaybackSourceType.BROWSE, "local:all"),
                                        )
                                    }
                                },
                                listState = subListState,
                            )
                        } else if (pageRoute == AppRoute.HomeMadeForYou) {
                            val subListState = remember(pageEntryId) {
                                libraryCategoryListStates.getOrPut(pageEntryId) { LazyListState() }
                            }
                            MadeForYouScreen(
                                items = madeForYouItems,
                                sort = madeForYouSort,
                                contentPadding = listPadding,
                                onOpenMix = viewModel::openMadeForYouMix,
                                onLongPressMix = { entry ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = entry.browseId,
                                            title = entry.title,
                                            subtitle = entry.subtitle,
                                            thumbnailUrl = entry.firstArtworkUrl,
                                            type = BrowseType.PLAYLIST,
                                            songs = entry.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                listState = subListState,
                            )
                        } else if (pageRoute == AppRoute.LibraryGenres) {
                            val subListState = remember(pageEntryId) {
                                libraryCategoryListStates.getOrPut(pageEntryId) { LazyListState() }
                            }
                            LibraryGenresScreen(
                                songs = librarySongs,
                                genresByKey = localGenresByKey,
                                sort = genresSort,
                                contentPadding = listPadding,
                                onOpenGenre = viewModel::openLocalGroup,
                                onLongPressGenre = { group ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl,
                                            type = BrowseType.PLAYLIST,
                                            songs = group.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                listState = subListState,
                            )
                        } else if (pageRoute == AppRoute.LibraryFolders) {
                            val subListState = remember(pageEntryId) {
                                libraryCategoryListStates.getOrPut(pageEntryId) { LazyListState() }
                            }
                            LibraryFoldersScreen(
                                songs = librarySongs,
                                sort = foldersSort,
                                contentPadding = listPadding,
                                onOpenFolder = viewModel::openLocalGroup,
                                onLongPressFolder = { group ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl,
                                            type = BrowseType.PLAYLIST,
                                            songs = group.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                listState = subListState,
                            )
                        } else if (pageRoute == AppRoute.Replay) {
                            ReplayScreen(
                                state = replay,
                                holder = profile.name,
                                onPeriodChange = setReplayPeriod,
                                onOpenStory = { replayStory = it },
                                onPlaySong = { song ->
                                    playRadio(song, QueueSource(replayLabel, PlaybackSourceType.REPLAY))
                                },
                                // Pushed over Replay, so back returns to it.
                                onOpenArtist = { id, name ->
                                    openByName(id, name, null, BrowseType.ARTIST)
                                },
                                onOpenAlbum = { id, title, artist, art ->
                                    openByName(id, title, artist, BrowseType.ALBUM, art)
                                },
                                onShare = {
                                    replaySharePage = null
                                    showReplayShare = true
                                },
                                contentPadding = routePadding,
                                listState = replayListState,
                                landingPage = replayLandingPage,
                            )
                        } else if (pageRoute != null && pageRoute.isSettingsSheetContentRoute()) {
                            val standalonePadding = if (pageRoute == AppRoute.Profile || pageRoute == AppRoute.ProfileEdit) {
                                routePadding
                            } else {
                                settingsPadding
                            }
                            renderSettingsFamilyRoute(pageRoute, standalonePadding, settingsOpen)
                        } else if (page != null) {
                            val folder = if (page.browseId.isDeviceFolder()) {
                                val isDevice = page.browseId == "local:all"
                                LocalFolder(
                                    state = localFolderStates.getOrPut(page.browseId) { LocalFolderState() },
                                    sort = folderSortOf(page.browseId),
                                    viewType = folderViewTypeOf(page.browseId),
                                    selectable = false,
                                    onOpenGroup = viewModel::openLocalGroup,
                                    onGroupLongPress = { group ->
                                        openBrowseMenu(
                                            BrowseTarget(
                                                browseId = group.browseId,
                                                title = group.title,
                                                subtitle = group.subtitle,
                                                thumbnailUrl = group.thumbnailUrl,
                                                type = group.type,
                                                songs = group.songs,
                                            ),
                                        )
                                    },
                                    onDelete = null,
                                    onDownload = null,
                                    tabs = if (isDevice) LocalFolderTab.DEVICE else LocalFolderTab.BASIC,
                                    playlists = if (isDevice) offlinePlaylistGroups else emptyList(),
                                    onCreatePlaylist = if (isDevice) ({ creatingOfflinePlaylist = true }) else null,
                                )
                            } else {
                                null
                            }
                            // An album page's rows carry no album name of their own — the
                            // release is billed once, in the header the rows hang under — so
                            // the page title is stamped on as they leave for the download
                            // queue or the track menu. Without it every track saved from an
                            // album arrives in the Downloads folder with nothing to group it
                            // under, and its Albums tab stays empty however much is in it.
                            val withAlbum: (Song) -> Song = { song ->
                                if (page.type == BrowseType.ALBUM) {
                                    song.copy(albumName = song.albumName ?: page.title)
                                } else {
                                    song
                                }
                            }
                            // The visible list can be one render behind the page
                            // while fill-in is completing. For a local release
                            // handoff, cancel that fill and use the newest complete
                            // page snapshot; Cast deliberately keeps the old full
                            // queue path.
                            fun playDetailSongs(songs: List<Song>, index: Int) {
                                val source = QueueSource(
                                    page.title,
                                    PlaybackSourceType.BROWSE,
                                    page.browseId,
                                )
                                val selected = songs.getOrNull(index)
                                val pageKeys =
                                    (page.songs as? UiState.Success)?.data.orEmpty().map { it.contextEntryKey() }
                                val pageSongKeys = pageKeys.toHashSet()
                                val useBounded =
                                    (page.type == BrowseType.ALBUM || page.type == BrowseType.PLAYLIST) &&
                                        selected?.contextEntryKey()?.let(pageSongKeys::contains) == true &&
                                        // A sorted list plays as sorted, not in the page's order.
                                        inPageOrder(songs.map { it.contextEntryKey() }, pageKeys)
                                val latestPage = if (useBounded) {
                                    viewModel.takePlaybackContext(page.browseId)
                                } else {
                                    null
                                }
                                val latestSongs = latestPage
                                    ?.let { (it.songs as? UiState.Success)?.data.orEmpty() }
                                    ?.map(withAlbum)
                                    ?.takeIf { it.isNotEmpty() }
                                val queue = latestSongs ?: songs.map(withAlbum)
                                if (queue.isEmpty()) return
                                val queueIndex = selected?.let { tapped ->
                                    queue.indexOfFirst { it.contextEntryKey() == tapped.contextEntryKey() }
                                }?.takeIf { it >= 0 } ?: index
                                playFrom(
                                    queue,
                                    queueIndex.coerceIn(queue.indices),
                                    source,
                                    boundedContext = useBounded,
                                    continuationToken = latestPage?.continuation ?: page.continuation,
                                )
                            }
                            // This page's songs being rearranged, drawn in place of its list.
                            val reordering = reorderTarget?.takeIf { it.browseId == page.browseId }
                            DetailScreen(
                                page = page,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                listState = pageDetailListState,
                                activeShelf = detailActiveShelf,
                                onActiveShelfChange = { shelf ->
                                    if (shelf != null) navigator.push(AppRoute.ArtistShelf(page.browseId, shelf))
                                    else navigator.pop()
                                },
                                // Album/playlist playback hands the page snapshot to
                                // the service, which then owns continuation loading.
                                onSongClick = ::playDetailSongs,
                                onSongLongPress = { openSongMenu(withAlbum(it)) },
                                onSongSwipe = { onSongSwipe(withAlbum(it)) },
                                onPlay = { songs ->
                                    if (songs.isNotEmpty()) {
                                        // Play is the release in order, so a shuffle left on
                                        // from the last queue goes off before this one is built.
                                        QueueShuffle.disableForNextQueue()
                                        playDetailSongs(songs, 0)
                                    }
                                },
                                onShuffle = { songs ->
                                    if (songs.isNotEmpty()) {
                                        // Shuffle goes on first so the queue is built shuffled
                                        // as it is set — the random pick here only decides
                                        // which track leads it.
                                        QueueShuffle.enableForNextQueue()
                                        playDetailSongs(songs, songs.indices.random())
                                    }
                                },
                                onSectionItemClick = { item ->
                                    val video = shelfSong(item)?.takeIf { item.browseId == null }
                                    if (video != null) {
                                        // An artist's Videos shelf plays, from the page it is on.
                                        playRadio(video, QueueSource(page.title, PlaybackSourceType.BROWSE, page.browseId))
                                    } else {
                                        item.browseId?.let { id ->
                                            viewModel.openDetail(
                                                browseId = id,
                                                title = item.title,
                                                subtitle = item.subtitle,
                                                thumbnailUrl = item.thumbnailUrl,
                                                type = BrowseType.ALBUM,
                                            )
                                        }
                                    }
                                },
                                onSectionItemLongPress = onShelfLongPress,
                                // Only the page on its way in answers to the bar's
                                // search button; one fading out keeps its list whole.
                                searching = detailSearching && page.browseId == detail?.browseId,
                                onSearchingChange = { detailSearching = it },
                                onArtistClick = { id, name ->
                                    viewModel.openDetail(id, name, "Artist", null, BrowseType.ARTIST)
                                },
                                onAddSuggested = { song -> viewModel.addSuggestedSong(page.browseId, song) },
                                onToggleLibrary = null,
                                onToggleSubscription = null,
                                releaseLibrary = releaseLibrary,
                                onLoadReleaseLibrary = viewModel::loadReleaseLibrary,
                                onToggleReleaseLibrary = null,
                                songSort = songSort,
                                folder = folder,
                                contentPadding = listPadding,
                                reorder = if (reordering != null) {
                                    { palette ->
                                        ReorderPlaylistPage(
                                            playlist = reordering,
                                            entries = reorderEntries,
                                            saving = reorderSaving,
                                            palette = palette,
                                            contentPadding = PaddingValues(
                                                bottom = listPadding.calculateBottomPadding(),
                                            ),
                                            onClose = { reorderTarget = null },
                                            onSave = { reordered ->
                                                val original = (reorderEntries as? UiState.Success)?.data.orEmpty()
                                                reorderSaving = true
                                                viewModel.reorderPlaylist(reordering, original, reordered) { saved ->
                                                    reorderSaving = false
                                                    showQueueNotice(
                                                        resources.getString(
                                                            if (saved) R.string.playlist_reordered else R.string.reorder_failed,
                                                        ),
                                                    )
                                                    if (saved && reorderTarget == reordering) reorderTarget = null
                                                }
                                            },
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        } else when ((destination as? AppDestination.Tab)?.index ?: selectedTab) {
                            TAB_HOME -> HomeScreen(
                                state = visibleHomeState,
                                listState = homeListState,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                title = "",
                                onItemClick = { item, shelfTitle ->
                                    val song = shelfSong(item)
                                    // Hoisted because ShelfItem lives in :shared, and
                                    // Kotlin will not smart-cast a public nullable
                                    // property declared in another module.
                                    val browseId = item.browseId
                                    when {
                                        song != null -> playRadio(
                                            song,
                                            QueueSource(shelfTitle, PlaybackSourceType.HOME),
                                        )
                                        browseId != null -> viewModel.openDetail(
                                            browseId = browseId,
                                            title = item.title,
                                            subtitle = item.subtitle,
                                            thumbnailUrl = item.thumbnailUrl,
                                        )
                                    }
                                },
                                onItemLongPress = onShelfLongPress,
                                onRetry = viewModel::loadHome,
                                refreshing = MainViewModel.Feed.HOME in refreshing,
                                onRefresh = { viewModel.refresh(MainViewModel.Feed.HOME) },
                                pullState = homePull,
                                contentPadding = listPadding,
                                onLoadMore = viewModel::loadMoreHome,
                                loadingMore = homeLoadingMore,
                                recentlyPlayedLoading = homeRecentlyPlayedLoading && !hideRecents,
                                topPicks = topPicks,
                                topPicksLoading = topPicksLoading,
                                listenerName = profile.name.takeIf { it.isNotBlank() },
                                onTopPickClick = { pick, cardTitle ->
                                    viewModel.openTopPickDetail(
                                        pick = pick,
                                        cardTitle = cardTitle,
                                        updatedTodaySubtitle = updatedTodayLabel,
                                    ) { stationSongs ->
                                        if (stationSongs.isNotEmpty()) {
                                            playFrom(
                                                stationSongs,
                                                0,
                                                QueueSource(cardTitle, PlaybackSourceType.HOME, pick.browseId),
                                            )
                                        }
                                    }
                                },
                                // Nothing on Home is seen while the greeting covers it, or while nav transitions run.
                                artworkMotion = artworkMotion && !underlayController.pauseBars,
                                replayYear = replayYearBadge,
                                homeLayout = homeLayout,
                                onTopPickLongPress = { pick, cardTitle ->
                                    val songs = viewModel.songsForTopPick(pick)
                                    val browseId = pick.browseId
                                    when (pick.kind) {
                                        TopPickKind.LATEST_RELEASE -> browseId?.let {
                                            openBrowseMenu(
                                                BrowseTarget(
                                                    browseId = it,
                                                    title = pick.title.ifBlank { cardTitle },
                                                    subtitle = pick.subtitle,
                                                    thumbnailUrl = pick.images.firstOrNull(),
                                                    type = BrowseType.ALBUM,
                                                    songs = songs,
                                                    fromCard = true,
                                                ),
                                            )
                                        }
                                        TopPickKind.FEATURED_ARTIST -> browseId?.let {
                                            openBrowseMenu(
                                                BrowseTarget(
                                                    browseId = it,
                                                    title = pick.title.ifBlank { cardTitle },
                                                    subtitle = pick.subtitle,
                                                    thumbnailUrl = pick.images.firstOrNull(),
                                                    type = BrowseType.ARTIST,
                                                    songs = songs,
                                                    fromCard = true,
                                                ),
                                            )
                                        }
                                        else -> if (browseId != null || songs.isNotEmpty()) {
                                            openBrowseMenu(
                                                BrowseTarget(
                                                    browseId = browseId,
                                                    title = cardTitle,
                                                    subtitle = updatedTodayLabel,
                                                    thumbnailUrl = pick.images.firstOrNull()
                                                        ?: songs.firstNotNullOfOrNull { it.thumbnailUrl },
                                                    type = BrowseType.PLAYLIST,
                                                    songs = songs,
                                                    fromCard = true,
                                                ),
                                            )
                                        }
                                    }
                                },
                                onShowAllTopPicks = if (madeForYouItems.isNotEmpty()) {
                                    { navigator.push(AppRoute.HomeMadeForYou) }
                                } else {
                                    null
                                },
                            )
                            TAB_SEARCH -> SearchScreen(
                                query = query,
                                onQueryChange = viewModel::onQueryChange,
                                onSubmit = viewModel::submitSearch,
                                currentSong = player.song,
                                isPlaying = player.isPlaying,
                                listState = searchListState,
                                scrollResetTrigger = searchScrollReset,
                                focusRequested = searchFocusRequested,
                                onFocusHandled = { searchFocusRequested = false },
                                libraryResults = libraryResults,
                                onSongClick = { songs, index ->
                                    songs.getOrNull(index)?.let(viewModel::recordSearchSong)
                                    playFrom(
                                        songs,
                                        index,
                                        QueueSource(
                                            resources.getString(R.string.local_music),
                                            PlaybackSourceType.BROWSE,
                                            "local:all",
                                        ),
                                    )
                                },
                                onSongLongPress = openSongMenu,
                                onSongSwipe = onSongSwipe,
                                contentPadding = listPadding,
                                topPadding = topBarHeight() + 4.dp,
                                showField = false,
                                localSearchResults = localSearchResults,
                                activeFilter = searchFilter,
                                onFilterChange = viewModel::setSearchFilter,
                                recentHistory = searchHistory,
                                onHistoryClick = { entry ->
                                    val asSong = entry.toSong()
                                    when {
                                        entry.id.startsWith("q:") -> viewModel.searchFor(entry.title)
                                        asSong != null -> {
                                            viewModel.recordSearchSong(asSong)
                                            playRadio(
                                                asSong,
                                                QueueSource(
                                                    resources.getString(R.string.local_music),
                                                    PlaybackSourceType.SEARCH,
                                                    entry.id,
                                                ),
                                            )
                                        }
                                        else -> viewModel.openDetail(
                                            browseId = entry.id,
                                            title = entry.title,
                                            subtitle = entry.subtitle,
                                            thumbnailUrl = entry.artworkUrl,
                                        )
                                    }
                                },
                                onHistoryRemove = viewModel::removeSearchHistory,
                                onClearHistory = viewModel::clearSearchHistory,
                                onGroupClick = { group ->
                                    viewModel.recordSearchGroup(group)
                                    viewModel.openDetail(
                                        browseId = group.browseId,
                                        title = group.title,
                                        subtitle = group.subtitle,
                                        thumbnailUrl = group.thumbnailUrl,
                                        type = group.type,
                                    )
                                },
                                onGroupLongPress = { group ->
                                    onShelfLongPress(
                                        ShelfItem(
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl,
                                            videoId = null,
                                            browseId = group.browseId,
                                        ),
                                    )
                                },
                            )
                            else -> LibraryRootScreen(
                                layout = libraryLayout,
                                editingSections = editingLibrarySections,
                                onExitEditing = { editingLibrarySections = false },
                                onToggleSection = AppSettings::toggleLibrarySection,
                                onMoveSection = AppSettings::moveLibrarySection,
                                onOpenSection = { section ->
                                    editingLibrarySections = false
                                    val target = when (section) {
                                        LibrarySection.PLAYLISTS -> AppRoute.LibraryPlaylists
                                        LibrarySection.ARTISTS -> AppRoute.LibraryArtists
                                        LibrarySection.ALBUMS -> AppRoute.LibraryAlbums
                                        LibrarySection.SONGS -> AppRoute.LibrarySongs
                                        LibrarySection.GENRES -> AppRoute.LibraryGenres
                                        LibrarySection.FOLDERS -> AppRoute.LibraryFolders
                                    }
                                    navigator.push(target)
                                },
                                hasStoragePermission = hasStoragePermission,
                                onRequestPermission = { mediaPermissionLauncher.launch(mediaPermission) },
                                onOpenAudioFile = { openAudioFileLauncher.launch(arrayOf("audio/*")) },
                                songs = librarySongs,
                                yearsByKey = localYearsByKey,
                                listState = libraryListState,
                                refreshing = MainViewModel.Feed.LIBRARY in refreshing,
                                onRefresh = {
                                    viewModel.refresh(MainViewModel.Feed.LIBRARY)
                                    viewModel.loadLibrarySongs()
                                },
                                pullState = libraryPull,
                                contentPadding = listPadding,
                                onOpenAlbum = viewModel::openLocalGroup,
                                onPlaySingle = { song ->
                                    playRadio(
                                        song,
                                        QueueSource(
                                            recentlyAddedLabel,
                                            PlaybackSourceType.BROWSE,
                                            "local:all",
                                        ),
                                    )
                                },
                                onAlbumLongPress = { group ->
                                    openBrowseMenu(
                                        BrowseTarget(
                                            browseId = group.browseId,
                                            title = group.title,
                                            subtitle = group.subtitle,
                                            thumbnailUrl = group.thumbnailUrl
                                                ?: group.songs.firstNotNullOfOrNull { it.thumbnailUrl },
                                            type = BrowseType.ALBUM,
                                            songs = group.songs,
                                            fromCard = true,
                                        ),
                                    )
                                },
                                onSingleLongPress = openSongMenu,
                            )
                        }
                    }
                    // A pushed page keeps its saved state — a scroll position,
                    // a search typed into Settings — for as long as it is on
                    // the stack, so coming back to it finds it as it was left.
                    // Tabs keep theirs hoisted above, as they always have.
                    //
                    // The playing bars hold still with the player up, the app in
                    // the background, or this page on its way out: each frame of
                    // them redraws the page under the glass, for nobody.
                    val barsMotion = artworkMotion &&
                        key == mainNavStack.last().key &&
                        !underlayController.pauseBars
                    CompositionLocalProvider(LocalPlayingBarsMotion provides barsMotion) {
                        pageKeysSeen += key
                        pageStates.SaveableStateProvider(key, pageContent)
                    }
                }

                // The top-bar footprint is transparent on every page so the
                // shared app-level gradient is continuous; its controls float
                // as separate circles in both the glass and blur materials.
                val isDetailVisible = detail != null &&
                    (detail.type == BrowseType.ALBUM ||
                        detail.type == BrowseType.PLAYLIST ||
                        detail.type == BrowseType.ARTIST) &&
                    !isLocalDetail
                val isSettingsRoot = route == AppRoute.Settings
                val isSettingsCenterTitlePage = route is AppRoute.SettingsSection ||
                    route is AppRoute.SettingsChoice ||
                    route == AppRoute.SettingsAbout ||
                    route == AppRoute.Equalizer ||
                    route == AppRoute.EqualizerPresets
                val useSettingsTopFade = isSettingsRoot || isSettingsCenterTitlePage
                val settingsCanvasBg = settingsCanvasColor(MaterialTheme.colorScheme)
                val barDetailPalette = if (isDetailVisible) {
                    rememberArtworkPalette(imageUrl = detail.thumbnailUrl)
                } else {
                    detailPalette
                }
                val chromePageColor = when {
                    useSettingsTopFade || (settingsOpen && (route == AppRoute.Profile || route == AppRoute.ProfileEdit)) -> settingsCanvasBg
                    isDetailVisible -> barDetailPalette.background
                    else -> MaterialTheme.colorScheme.background
                }
                // Apple's scroll edge: what passes up under the status bar and the
                // controls is blurred — hardest at the top, none just below the
                // controls — rather than faded out to the page colour. It is a
                // Liquid Glass option: with glass off, the Progressive Blur setting
                // off, or under reduce dynamic blur, the bottom floor's own fade
                // stands in, turned upside down, so both edges share its curve
                // and colour.
                // On an artist page the photograph and logo run up under the status
                // bar, and either across them would only muddy them. It comes in as
                // the page scrolls past that header, when content starts passing
                // under the bar and needs the cover.
                //
                // Home's wordmark sits up there too, lifted under the bar by
                // HOME_TITLE_LIFT, and at rest the fade washed it out. It is held
                // off the same way, from the first pixel of scroll rather than
                // partway through, since the wordmark is the top of its heading.
                val artistListState = detail
                    ?.takeIf { isDetailVisible && it.type == BrowseType.ARTIST }
                    ?.let { detailListStates.getOrPut(it.browseId) { LazyListState() } }
                val homeHeadingVisible = route == null && detail == null && selectedTab == TAB_HOME
                val headerListState = artistListState ?: homeListState.takeIf { homeHeadingVisible }
                val fadeStart = if (artistListState != null) TOP_FADE_START else 0f
                val fadeRamp = if (artistListState != null) TOP_FADE_RAMP else 1f
                val topFadeAlpha by remember(headerListState, fadeStart, fadeRamp) {
                    derivedStateOf {
                        val list = headerListState ?: return@derivedStateOf 1f
                        if (list.firstVisibleItemIndex > 0) return@derivedStateOf 1f
                        val header = list.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == 0 }?.size?.toFloat()
                            ?: return@derivedStateOf 0f
                        ((list.firstVisibleItemScrollOffset - header * fadeStart) /
                            (header * fadeRamp)).coerceIn(0f, 1f)
                    }
                }
                if (!useSettingsTopFade) {
                    if (reduceDynamicBlur || !glassActive || !progressiveBlur) {
                        BottomFadeScrim(
                            pageColor = chromePageColor,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .rotate(180f)
                                .graphicsLayer { alpha = topFadeAlpha },
                        )
                    } else {
                        TopFadeBlur(
                            hazeState = hazeState,
                            pageColor = chromePageColor,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .graphicsLayer { alpha = topFadeAlpha },
                        )
                    }
                }

                val libraryRootVisible = route == null && detail == null && selectedTab == TAB_LIBRARY
                val homeTabVisible = route == null && detail == null && selectedTab == TAB_HOME
                val searchTabVisible = route == null && detail == null && selectedTab == TAB_SEARCH
                val isLibrarySubroute = route == AppRoute.LibraryPlaylists ||
                    route == AppRoute.LibraryArtists ||
                    route == AppRoute.LibraryAlbums ||
                    route == AppRoute.LibrarySongs ||
                    route == AppRoute.LibraryGenres ||
                    route == AppRoute.LibraryFolders
                val isCollectionListRoute = isLibrarySubroute || route == AppRoute.HomeMadeForYou
                val isLocalArtistDetail = detail != null &&
                    !isLocalDetail &&
                    detail.type == BrowseType.ARTIST &&
                    LocalGroups.isArtist(detail.browseId)
                val hasToolbarActionsBesideSettings = !settingsOpen && (
                    libraryRootVisible ||
                        isCollectionListRoute ||
                        route is AppRoute.LibraryShowAll ||
                        (isLocalDetail && detail != null) ||
                        isLocalArtistDetail
                    )
                val standaloneProfileAvatar =
                    !settingsOpen && !isReleaseDetail && !hasToolbarActionsBesideSettings && profile.hasIdentity

                val activeLibEntryId = visibleEntry?.id
                val activeLibScrolled = when {
                    route == AppRoute.LibraryAlbums && albumsViewType == LibraryViewType.GRID ->
                        activeLibEntryId?.let { libraryAlbumGridStates[it] }?.let {
                            it.firstVisibleItemIndex > 0 || it.firstVisibleItemScrollOffset > 24
                        } ?: false
                    isCollectionListRoute ->
                        activeLibEntryId?.let { libraryCategoryListStates[it] }?.let {
                            it.firstVisibleItemIndex > 0 || it.firstVisibleItemScrollOffset > 24
                        } ?: false
                    else -> false
                }
                val scrollingTabActionsListState = when {
                    homeTabVisible -> homeListState
                    libraryRootVisible && !editingLibrarySections -> libraryListState
                    else -> null
                }
                val actionsScrollOffsetProvider = remember(scrollingTabActionsListState) {
                    scrollingTabActionsListState?.let { tabListState ->
                        {
                            if (tabListState.firstVisibleItemIndex > 0) 10_000f
                            else tabListState.firstVisibleItemScrollOffset.toFloat()
                        }
                    }
                }
                val searchScrolled by remember(searchListState) {
                    derivedStateOf {
                        searchListState.firstVisibleItemIndex > 0 ||
                            searchListState.firstVisibleItemScrollOffset > 12
                    }
                }

                FrostedTopBar(
                    title = when (route) {
                        AppRoute.History -> stringResource(R.string.history)
                        AppRoute.HomeMadeForYou -> stringResource(R.string.made_for_you)
                        AppRoute.LibraryPlaylists -> stringResource(R.string.playlists)
                        AppRoute.LibraryArtists -> stringResource(R.string.artists)
                        AppRoute.LibraryAlbums -> stringResource(R.string.albums)
                        AppRoute.LibrarySongs -> stringResource(R.string.library_songs)
                        AppRoute.LibraryGenres -> stringResource(R.string.library_genres)
                        AppRoute.LibraryFolders -> stringResource(R.string.library_folders)
                        is AppRoute.LibraryShowAll -> route.shelf.title
                        is AppRoute.ArtistShelf -> route.shelf.title
                        AppRoute.Equalizer -> stringResource(R.string.equalizer)
                        AppRoute.Settings -> stringResource(R.string.settings)
                        AppRoute.SettingsAbout -> stringResource(R.string.about_and_licenses)
                        AppRoute.Profile -> stringResource(R.string.profile_title)
                        AppRoute.ProfileEdit -> stringResource(R.string.profile_edit_action)
                        is AppRoute.SettingsSection -> stringResource(route.category.title)
                        is AppRoute.SettingsChoice -> stringResource(route.choice.title)
                        AppRoute.EqualizerPresets -> stringResource(R.string.equalizer_preset)
                        AppRoute.Replay -> stringResource(R.string.replay)
                        null -> when {
                            detail != null && detailActiveShelf != null -> detailActiveShelf.title
                            detail != null -> detail.title
                            else -> tabs[selectedTab].label
                        }
                    },
                    // Every page, in either material, uses separated floating
                    // circles over the shared gradient — no full-width pane.
                    transparentBackdrop = true,
                    artworkPageChrome = true,
                    backButtonHazeState = hazeState,
                    actionsPillChrome = route != AppRoute.Settings && !standaloneProfileAvatar && !libraryRootVisible && !isCollectionListRoute,
                    leadingLargeTitle = isSettingsRoot,
                    showCenterTitle = isSettingsCenterTitlePage,
                    fadeBackdropColor = settingsCanvasBg.takeIf { useSettingsTopFade },
                    actionsScrollOffsetPx = actionsScrollOffsetProvider,
                    actionsVisible = !(searchTabVisible && searchScrolled),
                    trailingTitle = if (detail != null && detailActiveShelf != null) detail.title else null,
                    // Search has no large in-list header to hand the title back to —
                    // the field takes that space — so its bar title is always up.
                    scrolled = {
                        when {
                            // The page leads with its own large heading, so the bar
                            // stays out of the way until that has been scrolled off.
                            route == AppRoute.Replay -> replayScrolled
                            route == AppRoute.Profile -> profileScrolled
                            isCollectionListRoute -> activeLibScrolled
                            route != null -> true
                            detail != null && detailActiveShelf != null -> true
                            detail != null -> detailScrolled
                            else -> scrolled || selectedTab == TAB_SEARCH
                        }
                    },
                    refreshing = currentFeed != null && currentFeed in refreshing,
                    pullFraction = { currentPull?.distanceFraction ?: 0f },
                    // The same step the back gesture takes — see [goBack] —
                    // offered on anything pushed over a tab (except Settings root, which closes via trailing ×).
                    onBack = when {
                        isSettingsRoot -> null
                        route != null || detail != null -> goBack
                        else -> null
                    },
                    modifier = Modifier.align(Alignment.TopCenter),
                    // Only on the Search tab itself, not on anything pushed over it.
                    accessory = if (
                        selectedTab == TAB_SEARCH && route == null && detail == null
                    ) {
                        {
                            // The search field lives up here in the bar, beside the
                            // settings button, so it answers the nav bar's Search tap
                            // itself: focus and keyboard, the way the page used to.
                            val keyboard = LocalSoftwareKeyboardController.current
                            LaunchedEffect(searchFocusRequested) {
                                if (searchFocusRequested) {
                                    searchFieldFocus.requestFocus()
                                    keyboard?.show()
                                    searchFocusRequested = false
                                }
                            }
                            SearchField(
                                query = query,
                                onQueryChange = viewModel::onQueryChange,
                                onSubmit = viewModel::submitSearch,
                                focusRequester = searchFieldFocus,
                            )
                        }
                    } else null,
                    actions = {
                        if (isSettingsRoot) {
                            ArtworkCircleAction(
                                icon = dev.heyshaquib.melodrift.ui.icons.SfIcons.Close,
                                contentDescription = stringResource(R.string.close),
                                onClick = goBack,
                                hazeState = hazeState,
                            )
                        } else if (!settingsOpen) {
                            // Library root displays TWO separated liquid-glass pills:
                            // [Edit Sections] and [History | Settings/Avatar], morphing
                            // to an accent circular Done button while editing sections.
                            if (libraryRootVisible) {
                                val barPace = rememberMotionPace()
                                AnimatedContent(
                                    targetState = editingLibrarySections,
                                    contentAlignment = Alignment.CenterEnd,
                                    transitionSpec = {
                                        if (reduceMotion) {
                                            fadeIn(androidx.compose.animation.core.snap()) togetherWith
                                                fadeOut(androidx.compose.animation.core.snap())
                                        } else {
                                            (fadeIn(MornyeMotion.effectsSpring(barPace)) +
                                                androidx.compose.animation.scaleIn(
                                                    MornyeMotion.glassMorphSpring(barPace),
                                                    initialScale = 0.85f,
                                                )) togetherWith (
                                                fadeOut(MornyeMotion.effectsFastSpring(barPace)) +
                                                    androidx.compose.animation.scaleOut(
                                                        MornyeMotion.fastSpring(barPace),
                                                        targetScale = 0.85f,
                                                    )
                                                )
                                        }.using(SizeTransform(clip = false))
                                    },
                                    label = "library_topbar_actions",
                                ) { editing ->
                                    if (editing) {
                                        AccentDoneCircleButton(
                                            contentDescription = stringResource(R.string.library_done),
                                            onClick = { editingLibrarySections = false },
                                        )
                                    } else {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                                                contentDescription = stringResource(R.string.edit_sections),
                                                onClick = { editingLibrarySections = true },
                                                hazeState = hazeState,
                                            )
                                            ArtworkPageActions(hazeState = hazeState) {
                                                IconButton(
                                                    onClick = {
                                                        navigator.push(AppRoute.History)
                                                        viewModel.loadHistory()
                                                    },
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.History,
                                                        contentDescription = stringResource(R.string.listening_history),
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                                TopBarSettingsButton(
                                                    onClick = { navigator.push(AppRoute.Settings) },
                                                    profile = profile,
                                                    standalone = false,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (isCollectionListRoute) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    when (route) {
                                        AppRoute.LibraryPlaylists -> {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                                contentDescription = stringResource(R.string.new_playlist),
                                                onClick = { creatingOfflinePlaylist = true },
                                                hazeState = hazeState,
                                            )
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_library),
                                                onClick = { playlistsSortMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                            ArtworkCircleAction(
                                                icon = Icons.Rounded.MoreHoriz,
                                                contentDescription = stringResource(R.string.more),
                                                onClick = { playlistsMoreMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                        }
                                        AppRoute.LibraryArtists -> {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_library),
                                                onClick = { artistsSortMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                        }
                                        AppRoute.LibraryAlbums -> {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_library),
                                                onClick = { albumsSortMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                            ArtworkCircleAction(
                                                icon = Icons.Rounded.MoreHoriz,
                                                contentDescription = stringResource(R.string.more),
                                                onClick = { albumsMoreMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                        }
                                        AppRoute.LibrarySongs -> {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_songs),
                                                onClick = { songsSortMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                            ArtworkCircleAction(
                                                icon = Icons.Rounded.MoreHoriz,
                                                contentDescription = stringResource(R.string.more),
                                                onClick = { songsMoreMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                        }
                                        AppRoute.HomeMadeForYou -> {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_library),
                                                onClick = { madeForYouSortMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                            ArtworkCircleAction(
                                                icon = Icons.Rounded.MoreHoriz,
                                                contentDescription = stringResource(R.string.more),
                                                onClick = { madeForYouMoreMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                        }
                                        AppRoute.LibraryGenres -> {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_library),
                                                onClick = { genresSortMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                        }
                                        AppRoute.LibraryFolders -> {
                                            ArtworkCircleAction(
                                                icon = Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_music),
                                                onClick = { foldersSortMenuOpen = true },
                                                hazeState = hazeState,
                                            )
                                        }
                                    }
                                }
                            } else {
                                if (route is AppRoute.LibraryShowAll) {
                                    Box {
                                        IconButton(onClick = { librarySortMenuOpen = true }) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Sort,
                                                contentDescription = stringResource(R.string.sort_library),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = librarySortMenuOpen,
                                            onDismissRequest = { librarySortMenuOpen = false },
                                        ) {
                                            LibrarySort.entries.forEach { option ->
                                                DropdownMenuItem(
                                                    text = { Text(option.localizedLabel()) },
                                                    trailingIcon = if (option == librarySort) {
                                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                                    } else null,
                                                    onClick = {
                                                        AppSettings.setLibrarySort(option)
                                                        librarySortMenuOpen = false
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                // Sort, only on an album or playlist page or a device
                                // folder — an artist page has no single track list to
                                // reorder. A folder's opens its own menu: its sort
                                // orders, and list or grid for its tabs.
                                //
                                // Search and the overflow flank it, as the share and
                                // "…" pair do on Apple Music's album page: the header
                                // below is left with just the sleeve, the title and
                                // Shuffle / Play / Add.
                                if ((isReleaseDetail || isLocalDetail) && detail != null) {
                                    val releaseSongs = (detail.songs as? UiState.Success)?.data.orEmpty()
                                    if (releaseSongs.isNotEmpty()) {
                                        IconButton(onClick = { detailSearching = !detailSearching }) {
                                            Icon(
                                                if (detailSearching) Icons.Rounded.Close else MelodriftIcons.Search,
                                                contentDescription = stringResource(
                                                    if (detailSearching) R.string.close_search else R.string.search_this_list,
                                                ),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { if (isLocalDetail) folderMenuOpen = true else songSortMenuOpen = true },
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.Sort,
                                            contentDescription = stringResource(
                                                if (isLocalDetail) R.string.sort_music else R.string.sort_songs,
                                            ),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    if (isReleaseDetail && releaseSongs.isNotEmpty()) {
                                        IconButton(
                                            modifier = Modifier.menuAnchor(),
                                            onClick = {
                                                openBrowseMenu(BrowseTarget(
                                                    browseId = detail.browseId,
                                                    title = detail.title,
                                                    subtitle = detail.subtitle,
                                                    thumbnailUrl = detail.thumbnailUrl,
                                                    type = detail.type,
                                                    songs = releaseSongs.sortedForDetail(songSort).map { song ->
                                                        if (detail.type == BrowseType.ALBUM) {
                                                            song.copy(albumName = song.albumName ?: detail.title)
                                                        } else {
                                                            song
                                                        }
                                                    },
                                                    fromCard = false,
                                                ))
                                            },
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreHoriz,
                                                contentDescription = stringResource(R.string.more),
                                                tint = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                                val localArtistDetail = detail.takeIf { isLocalArtistDetail }
                                if (localArtistDetail != null) {
                                    val artistSongs = (localArtistDetail.songs as? UiState.Success)?.data.orEmpty()
                                    IconButton(
                                        modifier = Modifier.menuAnchor(),
                                        onClick = {
                                            openBrowseMenu(
                                                BrowseTarget(
                                                    browseId = localArtistDetail.browseId,
                                                    title = localArtistDetail.title,
                                                    subtitle = localArtistDetail.subtitle,
                                                    thumbnailUrl = localArtistDetail.thumbnailUrl,
                                                    type = BrowseType.ARTIST,
                                                    songs = artistSongs,
                                                    fromCard = false,
                                                ),
                                            )
                                        },
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreHoriz,
                                            contentDescription = stringResource(R.string.more),
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                                // Not on a release page, whose pill already carries
                                // three of its own controls — Apple Music leaves the
                                // profile off its album pages too.
                                if (!isReleaseDetail) TopBarSettingsButton(
                                    onClick = { navigator.push(AppRoute.Settings) },
                                    profile = profile,
                                    standalone = standaloneProfileAvatar,
                                )
                            }
                        }
                    },
                )

                if (!settingsOpen) {
                    // Drawn before the bars so their own glass reads on top of it.
                    BottomFadeScrim(
                        withMiniPlayer = player.song != null,
                        // Not the wash: by the foot of the screen the page has finished
                        // easing out of it and into this, so this is what is actually
                        // under the tab bar.
                        pageColor = chromePageColor,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // Whichever bar is drawing reports its height here, for the
                    // guard to read at layout — never in composition, see the guard.
                    val floatingBarsHeight = remember { mutableIntStateOf(0) }
                    FloatingBarsTapGuard(
                        barsHeight = { floatingBarsHeight.intValue },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )

                    // One tab handler, whichever bar is drawing it.
                    // A tab is a fresh start: everything pushed over the old one —
                    // routes and release pages alike — goes with it.
                    val onTabSelected: (Int) -> Unit = { index ->
                        navigator.clear()
                        selectedTab = index

                        // Every search tab tap resets the field, requests audio access if
                        // still ungranted, focuses it, and opens the keyboard.
                        if (index == TAB_SEARCH) {
                            if (!LocalMediaRepository.hasStoragePermission(context)) {
                                mediaPermissionLauncher.launch(mediaPermission)
                            }
                            viewModel.onQueryChange("")
                            viewModel.loadLibrarySongs()
                            searchFocusRequested = true
                        }
                    }

                    val haptics = rememberHaptics()
                    val scrollScope = rememberCoroutineScope()
                    var scrollJob by remember { mutableStateOf<Job?>(null) }
                    /** Scroll the current tab's list back to top when the active tab is tapped (excludes Search). */
                    val onActiveTabTap: () -> Unit = fun() {
                        // Capture overlay state at tap time, before any navigation handler clears it.
                        if (route != null || detail != null) return
                        if (selectedTab == TAB_SEARCH) return
                        haptics.play(Haptic.Select)
                        scrollJob?.cancel()
                        scrollJob = scrollScope.launch {
                            currentListState.scrollToTopEased()
                        }
                    }

                    val miniArtwork = rememberMiniAutoMixArtwork(player.song, player.queue, player.queueIndex)
                    if (glassActive) Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .widthIn(max = FLOATING_BAR_MAX_WIDTH)
                            .fillMaxWidth()
                            .onSizeChanged { floatingBarsHeight.intValue = it.height },
                    ) {
                        QueueActionNoticeHost(queueNotice)
                        // Liquid glass replaces the two stacked bars with the single
                        // component they are stacked to imitate: the now playing
                        // controls dock into the tab bar rather than riding above it,
                        // and the pair folds together on scroll. See [GlassNavBar].
                        GlassNavBar(
                            tabs = tabs,
                            selectedIndex = selectedTab,
                            onTabSelected = onTabSelected,
                            scrollConnection = navBarScroll,
                            song = player.song,
                            isPlaying = player.isPlaying,
                            isLoading = playPauseBusy,
                            animationsActive = !showNowPlaying,
                            onPlayPause = {
                                togglePlayPause()
                            },
                            onNext = { controller?.seekToNextMediaItem() },
                            onPrevious = { controller?.seekToPrevious() },
                            onExpand = if (reducePlayerMotion) {
                                { showNowPlaying = true }
                            } else {
                                playerSheetMotion::open
                            },
                            dock = activeDock,
                            pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                            modifier = Modifier.fillMaxWidth(),
                            onActiveTabTap = onActiveTabTap,
                            autoMixArtwork = miniArtwork,
                            onMiniPlayerLongPress = { player.song?.let(openMiniPlayerMenu) },
                        )
                    } else Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            // Capped and centred rather than run to the page's edges
                            // — see [FLOATING_BAR_MAX_WIDTH]. It sits on the Column
                            // rather than on each bar so the two are held to the same
                            // width and keep the shared left and right edge they have
                            // on a phone. Before fillMaxWidth, so the fill has
                            // already been bounded by the time it is applied.
                            .widthIn(max = FLOATING_BAR_MAX_WIDTH)
                            .fillMaxWidth()
                            .onSizeChanged { floatingBarsHeight.intValue = it.height },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        QueueActionNoticeHost(queueNotice)
                        player.song?.let { song ->
                            MiniPlayer(
                                song = song,
                                isPlaying = player.isPlaying,
                                isLoading = playPauseBusy,
                                animationsActive = !showNowPlaying,
                                hazeState = hazeState,
                                onPlayPause = {
                                    togglePlayPause()
                                },
                                onNext = { controller?.seekToNextMediaItem() },
                                onPrevious = { controller?.seekToPrevious() },
                                onExpand = if (reducePlayerMotion) {
                                    { showNowPlaying = true }
                                } else {
                                    playerSheetMotion::open
                                },
                                dock = activeDock,
                                pull = playerSheetMotion.takeIf { !reducePlayerMotion },
                                modifier = Modifier.fillMaxWidth(),
                                autoMixArtwork = miniArtwork,
                                onLongPress = { openMiniPlayerMenu(song) },
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        FloatingBottomBar(
                            tabs = tabs,
                            selectedIndex = selectedTab,
                            hazeState = hazeState,
                            onTabSelected = onTabSelected,
                            onActiveTabTap = onActiveTabTap,
                        )
                    }
                }
            }

        }
        }
        }

        // Option 1B iOS-style Settings Modal Sheet hovering above the scaled underlay.
        val settingsOverlayHazeState = if (settingsPartition.isOpen) settingsHazeState else hazeState
        SettingsSheetHost(
            partition = settingsPartition,
            pageStates = pageStates,
            hasBlockingChildOverlay = showHomeLayoutEditor ||
                showAppLanguage ||
                showLyricsSources ||
                showTranslationLanguage ||
                showLibrefmLogin ||
                showLibrefmEndpoint ||
                showListenBrainzToken ||
                confirmBitPerfect != null ||
                confirmFixedVolume ||
                dev.heyshaquib.melodrift.ui.screens.KaraokeAlert.asking ||
                (replayDrawable && replayStory != null) ||
                showReplayShare ||
                showProfileShare ||
                (showNowPlaying && playerSong != null),
            bottomPadding = settingsBottomPadding,
            onDepthChanged = { depth ->
                val covers = depth > 0.2f
                if (settingsSheetCoversStatusBar != covers) {
                    settingsSheetCoversStatusBar = covers
                }
            },
            onDismissAll = { rootEntryId -> navigator.popFrom(rootEntryId) },
            onPopWithinSheet = { navigator.pop() },
            onBackPressedOverride = if (route == AppRoute.ProfileEdit) profileEditCloseHandler else null,
            renderRoute = { targetRoute, sheetContentPadding ->
                renderSettingsFamilyRoute(targetRoute, sheetContentPadding, false)
            },
            hazeState = settingsHazeState,
        )

        val playerRaised = showNowPlaying && playerSong != null

        // ---- The page's still, for a menu hung over it ----
        // Taken as a ⋮ or ⋯ menu opens over a page, let go once it has played
        // its way out — see [pageBackdrop]. Read in a scope of its own, as
        // the menus are below, so a menu opening recomposes only this.
        Isolated {
            val pageMenuUp =
                (songActions != null && songMenuOrigin == null && !(menuFromPlayer && playerRaised)) ||
                    (browseActions != null && browseMenuOrigin == null && !browseRenameInSheet)
            LaunchedEffect(pageMenuUp, reduceDynamicBlur) {
                if (pageMenuUp && !reduceDynamicBlur && isGlassSupported()) {
                    pageBackdrop.capture()
                } else {
                    delay(SNAPSHOT_RELEASE_DELAY_MS)
                    pageBackdrop.release()
                }
            }
        }

        // ---- Long-press track actions ----
        // One body for every frame the track menu comes in: the panel hung off
        // a ⋮ or the player's ⋯, and the one a held row lifts into. Every
        // callback below is the same in each; only the frame differs.
        val songMenuBody: @Composable (Song) -> Unit = { song ->
            val fromPlayer = menuFromPlayer
            val fromQueue = menuFromQueue
            val openPage: (String, String, String, BrowseType) -> Unit = { id, title, sub, type ->
                songActions = null
                dismissPlayer()
                val art = song.thumbnailUrl.takeUnless { type == BrowseType.ARTIST }
                viewModel.openDetail(id, title, sub, art, type)
            }
            val editable = viewModel.editablePlaylist(detail?.browseId)
                ?.takeIf { !fromPlayer && song.setVideoId != null }
            val automixOn by AppSettings.smartFadeEnabled.collectAsStateWithLifecycle()
            SongActionsMenu(
                song = song,
                fromQueue = fromQueue,
                likeStatus = likeStatusOf(song),
                onPlayNext = { playNext(song); songActions = null },
                onAddToQueue = { addToQueue(song); songActions = null },
                onToggleLike = { toggleLikeOf(song) },
                onToggleDislike = {
                    val previousStatus = viewModel.toggleDislike(song.videoId)
                    if (
                        previousStatus != null &&
                        shouldSkipAfterDislike(
                            previousStatus = previousStatus,
                            targetVideoId = song.videoId,
                            currentVideoId = player.song?.videoId,
                        )
                    ) {
                        controller?.seekToNextMediaItem()
                    }
                },
                onAddToPlaylist = {
                    songActions = null
                    if (song.localUri != null && (song.videoId.startsWith("content://") || song.videoId.startsWith("file://"))) {
                        offlinePlaylistTarget = song
                    } else {
                        viewModel.loadPlaylists()
                        playlistTarget = song
                    }
                },
                onRemoveFromPlaylist = editable?.let {
                    {
                        songActions = null
                        viewModel.removeFromPlaylist(it.browseId, song)
                    }
                } ?: detail?.browseId
                    ?.takeIf { !fromPlayer && song.localUri != null && OfflinePlaylists.isOfflinePlaylist(it) }
                    ?.let { id ->
                        {
                            songActions = null
                            OfflinePlaylists.remove(id, song)
                        }
                    },
                onRemoveFromHistory = song.feedbackToken?.takeIf { menuFromHistory }?.let { token ->
                    {
                        songActions = null
                        viewModel.removeFromHistory(token, onFailure = {
                            Toast.makeText(context, R.string.remove_from_history_failed, Toast.LENGTH_SHORT).show()
                        })
                    }
                },
                onOpenAlbum = { id ->
                    openPage(
                        id,
                        song.albumName ?: song.title,
                        song.artist,
                        BrowseType.ALBUM,
                    )
                },
                onOpenArtist = { credited ->
                    // One credit has one page; a collaboration has one per
                    // name, and the menu row alone cannot say which was meant.
                    // Hand the whole list to a picker rather than opening the
                    // lead and leaving the rest unreachable.
                    if (credited.size > 1) {
                        songActions = null
                        artistPickerTarget = song
                    } else {
                        credited.firstOrNull()?.let { only ->
                            only.browseId?.let { id ->
                                openPage(id, only.name, resources.getString(R.string.artist), BrowseType.ARTIST)
                            }
                        }
                    }
                },
                resolvingLinks = false,
                showSleepTimer = fromPlayer && !fromQueue,
                onShare = null,
                onCopyLog = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        scope.launch {
                            val text = TrackLog.forTrack(song, NerdStats.current.value)
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("track_log", text)))
                            // The line count, not just "copied": it is the
                            // one thing the system's own paste confirmation
                            // doesn't say, and an empty log is a real
                            // outcome worth seeing rather than a silent one.
                            Toast.makeText(
                                context,
                                resources.getQuantityString(
                                    R.plurals.log_copied_line_count,
                                    text.lineSequence().count(),
                                    text.lineSequence().count(),
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                } else {
                    null
                },
                onLyricsOffset = if (fromPlayer && !fromQueue) {
                    {
                        songActions = null
                        showLyricsOffset = true
                    }
                } else {
                    null
                },
                // The popup lives in the player, so the menu only has to close
                // and ask for it; it lays the next transition out on its own.
                onAutomixOverview = if (fromPlayer && !fromQueue && automixOn) {
                    {
                        songActions = null
                        MixViewRequest.open = true
                    }
                } else {
                    null
                },
            )
        }
        // ---- Now Playing ----
        if (playerRaised) {
            // What rememberModalBottomSheetState builds, but able to start open,
            // and with every hide routed through [playerSheetMotion] — a drag
            // released low, a back press, a tap on the scrim. Refused here and
            // carried out there, on a curve slow enough to watch the artwork
            // fly home on, rather than on the sheet's own.
            val sheetDensity = LocalDensity.current
            val confirmSheetValue: (SheetValue) -> Boolean = { value ->
                // Read when asked, not when the sheet was made: the setting
                // can change while the player is up.
                if (value == SheetValue.Hidden && !reducePlayerMotion) {
                    playerSheetMotion.close()
                    false
                } else {
                    true
                }
            }
            val nowPlayingSheetState = rememberSaveable(
                saver = SheetState.Saver(
                    skipPartiallyExpanded = true,
                    confirmValueChange = confirmSheetValue,
                    density = sheetDensity,
                    skipHiddenState = false,
                ),
            ) {
                SheetState(
                    skipPartiallyExpanded = true,
                    density = sheetDensity,
                    // Already open when the app is the one raising it: its
                    // content is held down, and slid up, by the motion.
                    initialValue = if (playerSheetMotion.holding) SheetValue.Expanded else SheetValue.Hidden,
                    confirmValueChange = confirmSheetValue,
                )
            }
            DisposableEffect(nowPlayingSheetState) {
                playerSheetMotion.sheet = nowPlayingSheetState
                playerDock.sheetOffset = playerSheetMotion::position
                onDispose {
                    playerDock.sheetOffset = null
                    playerSheetMotion.onSheetGone()
                }
            }
            ModalBottomSheet(
                onDismissRequest = { showNowPlaying = false },
                sheetState = nowPlayingSheetState,
                // None of M3's: it follows the sheet's own animation, which is
                // no longer what moves the player. The player draws its own,
                // off where the player actually is — see the content below.
                scrimColor = if (reducePlayerMotion) BottomSheetDefaults.ScrimColor else Color.Transparent,
                // The player fills the screen and paints its own background to
                // the very top, so the sheet's default 28.dp top corners would
                // only cut two notches out of the artwork behind the status bar.
                // Square, and not clipped along its top — see [PlayerSheetShape].
                shape = PlayerSheetShape,
                containerColor = Color.Transparent,
                dragHandle = null,
                contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
                // M3 caps a bottom sheet at [BottomSheetDefaults.SheetMaxWidth]
                // (640.dp) and centres it once the window is wider than that —
                // built for a sheet that's meant to look like a sheet next to
                // visible content either side. This one is the whole player;
                // capped at 640dp on a tablet it renders as a narrow card with
                // the page it's supposed to be covering visible down both
                // sides. Unspecified opts out of the cap entirely, so the
                // sheet always spans the full window this app draws it for.
                sheetMaxWidth = Dp.Unspecified,
                // Back is the app's to carry out, like every other close — see
                // the handler below. Left to M3, a back press is the one close
                // that never asks `confirmValueChange`: the sheet hides itself
                // straight away on its own curve, then the window leaves on its
                // exit animation with the artwork still drawn in it.
                properties = ModalBottomSheetProperties(shouldDismissOnBackPress = reducePlayerMotion),
            ) {
                // With M3's own back off, the dialog's dispatcher ends here.
                // Composed ahead of the player, so the player's own handlers —
                // the lyrics and the queue putting themselves away first — are
                // newer and are asked before this one.
                BackHandler(enabled = !reducePlayerMotion) { playerSheetMotion.close() }
                // Keeps a sheet still "settling" after a lyrics or queue
                // scroll from taking the next touch meant for that list.
                // See [PlayerSheetMotion.attachWindow].
                val sheetWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
                val playerView = LocalView.current
                val keepScreenOn by AppSettings.keepScreenOn.collectAsStateWithLifecycle()
                if (keepScreenOn) {
                    DisposableEffect(playerView) {
                        playerView.keepScreenOn = true
                        onDispose { playerView.keepScreenOn = false }
                    }
                }
                // The player's window holds focus while it is up, so the volume
                // keys reach it rather than the activity.
                DacVolumeKeys()
                DisposableEffect(sheetWindow, reducePlayerMotion) {
                    if (!reducePlayerMotion) playerSheetMotion.attachWindow(sheetWindow)
                    onDispose { }
                }
                val playerMenuHaze = remember { HazeState() }
                Box(
                    Modifier
                        // Where the app is holding the player, if it is — see
                        // [PlayerSheetMotion.contentOffsetPx]. Placement only.
                        .offset { IntOffset(0, playerSheetMotion.contentOffsetPx()) }
                        // The dim behind the player, from the window's top to
                        // its bottom whatever the player's offset, and as deep
                        // as the player is open.
                        .drawBehind {
                            val open = playerDock.openFraction()
                            // Not at all under a portrait player that is fully up:
                            // its own background is opaque, and a full-screen
                            // blend behind it is paid on every frame the window
                            // draws for nothing anyone can see.
                            if (!reducePlayerMotion && open > 0f && !(open >= 1f && playerDock.attached)) {
                                val top = playerSheetMotion.position().takeUnless { it.isNaN() } ?: 0f
                                drawRect(
                                    color = Color.Black.copy(alpha = PLAYER_SCRIM_ALPHA * open),
                                    topLeft = Offset(0f, -top.toInt().toFloat()),
                                    size = Size(size.width, size.height),
                                )
                            }
                        }
                        .guardSheetFromContentTouches(nowPlayingSheetState)
                        // The sheet fills the window, so its height is the
                        // whole of its travel: hidden sits that far down.
                        .onSizeChanged {
                            playerDock.sheetTravel = it.height.toFloat()
                            playerSheetMotion.laidOut = true
                        },
                ) {
                    // The still the ⋯ menu below blurs under its panel — taken
                    // by the tap that opens it (see onOpenMenu), not the player
                    // live, which re-rendered all of it under the panel on every
                    // frame anything in it moved (see [SnapshotBackdrop]). Let
                    // go once the menu has played its way out. Drawn in this
                    // sheet's own window, as the menu has to be to sit above
                    // the player. Not under "reduce dynamic blur": the panel
                    // is opaque then.
                    val playerMenuUp = songActions != null && songMenuOrigin == null && menuFromPlayer
                    LaunchedEffect(playerMenuUp, reduceDynamicBlur) {
                        if (!playerMenuUp || reduceDynamicBlur) {
                            delay(SNAPSHOT_RELEASE_DELAY_MS)
                            playerBackdrop.release()
                        }
                    }
                    Box(
                        when {
                            reduceDynamicBlur -> Modifier
                            else -> Modifier.snapshotBackdropSource(playerBackdrop)
                        }.then(
                            if (reduceDynamicBlur) Modifier else Modifier.hazeSource(playerMenuHaze),
                        ),
                    ) {
                        CompositionLocalProvider(LocalPlayerDock provides activeDock) {
                            nowPlaying(playerSong)
                        }
                    }
                    IosMenuPopover(
                        item = songActions?.takeIf { songMenuOrigin == null && menuFromPlayer },
                        anchor = songMenuAnchor,
                        onDismiss = { songActions = null },
                        backdrop = playerBackdrop,
                        anchorId = songMenuAnchorId,
                    ) { song ->
                        songMenuBody(song)
                    }
                    HeldContextMenu(
                        item = songActions?.takeIf { menuFromPlayer },
                        held = songMenuOrigin,
                        hazeState = playerMenuHaze,
                        inPlayerSheet = true,
                        preview = if (menuFromQueue) {
                            { song -> dev.heyshaquib.melodrift.ui.player.QueueSongPreview(song) }
                        } else null,
                        onDismiss = { songActions = null },
                        onPreviewClick = { song ->
                            song.albumId?.let { id ->
                                songActions = null
                                dismissPlayer()
                                viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                            }
                        },
                    ) { song ->
                        songMenuBody(song)
                    }
                }
            }
        }

        // ---- Replay stories ----
        // Mounted out here rather than inside the pane above, because a story
        // covers the window: on a tablet the page is only the left half of the
        // row, and a story laid out inside it would run alongside the player
        // instead of over it.
        replayStory?.let { start ->
            replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
                ReplayStories(
                    summary = summary,
                    start = start,
                    onClose = { replayStory = null },
                    onShare = { card ->
                        replaySharePage = card
                        showReplayShare = true
                    },
                    paused = showReplayShare,
                )
            }
        }

        // ---- Share the Replay ----
        if (showReplayShare) {
            replay.summary?.takeUnless { it.isEmpty }?.let { summary ->
                ModalBottomSheet(
                    onDismissRequest = { showReplayShare = false },
                    // Straight to full height. The sheet is a picture and two
                    // buttons, and half-open it showed the picture with both
                    // buttons below the fold — a sheet whose only two controls
                    // need a drag to reach.
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    ReplayShareSheet(
                        summary = summary,
                        holder = profile.name,
                        memberSince = replay.memberSince,
                        page = replaySharePage,
                        onDismiss = { showReplayShare = false },
                    )
                }
            }
        }

        // ---- Share the Profile ----
        if (showProfileShare) {
            ProfileShareScreen(
                profile = profile,
                snapshot = profileSnapshot,
                currentSongArtworkUrl = player.song?.thumbnailUrl,
                onDismiss = { showProfileShare = false },
            )
        }

        // ---- Replay year story ----
        // Mounted over the window like the Replay story, for the same reason.
        dev.heyshaquib.melodrift.ui.replay.year.ReplayYearHost(
            year = replayYear,
            open = yearStoryOpen,
            onClose = { yearStoryOpen = false },
        )

        // ---- Track menu ----
        // In a recompose scope of its own: whether a menu is up is read in
        // here, and read in the app's own body it recomposed all of the app
        // on the frame the menu starts to grow — the stutter at the start of
        // its spring, blur or no blur.
        Isolated {
            // Drawn over everything, tab bar and mini player included, and kept
            // composed through its own exit — so it is not gated on songActions.
            HeldContextMenu(
                item = songActions?.takeUnless { menuFromPlayer && playerRaised },
                held = songMenuOrigin,
                hazeState = hazeState,
                onDismiss = { songActions = null },
                preview = if (menuFromQueue) {
                    { song -> dev.heyshaquib.melodrift.ui.player.QueueSongPreview(song) }
                } else null,
                // Tapping the lifted track opens its album, as Apple Music's does.
                onPreviewClick = { song ->
                    song.albumId?.let { id ->
                        songActions = null
                        dismissPlayer()
                        viewModel.openDetail(id, song.albumName ?: song.title, song.artist, song.thumbnailUrl, BrowseType.ALBUM)
                    }
                },
            ) { song ->
                songMenuBody(song)
            }
            // A tap on a ⋮ — or on the player's ⋯ while the player is part of the
            // page, as on a tablet — hangs the same menu off that button. While the
            // player is a sheet the sheet draws its own (above), so it can sit
            // over the player and blur it.
            // A player menu goes with the player: left up, it would carry on here,
            // over the page.
            LaunchedEffect(playerRaised) {
                if (!playerRaised && menuFromPlayer) songActions = null
            }
            IosMenuPopover(
                item = songActions?.takeIf { songMenuOrigin == null && !(menuFromPlayer && playerRaised) },
                anchor = songMenuAnchor,
                onDismiss = { songActions = null },
                backdrop = pageBackdrop,
                hazeState = hazeState,
                anchorId = songMenuAnchorId,
            ) { song ->
                songMenuBody(song)
            }
            // A closed menu forgets where it was held and what it hung off, so
            // whatever opens it next starts from nothing.
            LaunchedEffect(songActions == null) {
                if (songActions == null) {
                    songMenuOrigin = null
                    songMenuAnchor = null
                    songMenuAnchorId = 0L
                    menuFromQueue = false
                    menuFromHistory = false
                }
            }
        }

        queuePlaylistSongs?.let { targets ->
            val completion = queuePlaylistCompletion
            val finish: (Boolean) -> Unit = { completed ->
                completion?.complete(completed)
                if (queuePlaylistCompletion === completion) queuePlaylistSongs = null
            }
            key(completion) {
                QueuePlaylistPicker(
                    songs = targets,
                    viewModel = viewModel,
                    onNotice = { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() },
                    onComplete = { finish(true) },
                    onDismiss = { finish(false) },
                )
            }
        }

        if (showHomeLayoutEditor) {
            HomeLayoutEditorHost(
                state = visibleHomeState,
                includeTopPicks = !hideTopPicks,
                hazeState = settingsOverlayHazeState,
                onDismiss = { showHomeLayoutEditor = false },
            )
        }

        dev.heyshaquib.melodrift.ui.screens.KaraokeAlertHost(settingsOverlayHazeState)

        // ---- Pick which credited artist to open ----
        artistPickerTarget?.let { target ->
            ArtistPickerDialog(
                song = target,
                artists = target.openableArtists(),
                onDismiss = { artistPickerTarget = null },
                onPick = { artist ->
                    artistPickerTarget = null
                    artist.browseId?.let { id ->
                        dismissPlayer()
                        viewModel.openDetail(
                            browseId = id,
                            title = artist.name,
                            subtitle = resources.getString(R.string.artist),
                            thumbnailUrl = null,
                            type = BrowseType.ARTIST,
                        )
                    }
                },
            )
        }

        // ---- Add to playlist / new playlist ----
        // One sheet for both, because they are one decision: the list of
        // playlists with a way to make another. `creatingPlaylist` opens it
        // straight onto the form, which is what the Library tile means.
        if (playlistTarget != null || creatingPlaylist) {
            val target = playlistTarget
            val dismiss = {
                playlistTarget = null
                creatingPlaylist = false
            }
            PlaylistPickerSheet(
                playlists = playlists,
                loading = playlistsLoading,
                song = target,
                startCreating = target == null,
                onDismiss = dismiss,
                onAdd = { picked ->
                    target?.let { song ->
                        viewModel.addToPlaylists(picked, song) { added, alreadyThere, failed ->
                            // One line for the whole batch, saying the outcome
                            // that matters most: what went in, else that it was
                            // all there already, else that it didn't work.
                            showQueueNotice(
                                when {
                                    added > 1 -> resources.getQuantityString(
                                        R.plurals.added_to_playlists_notice, added, added,
                                    )
                                    added == 1 -> resources.getString(R.string.song_added_to_playlist)
                                    alreadyThere > 0 && failed == 0 ->
                                        resources.getString(R.string.song_already_in_playlist)
                                    else -> resources.getString(R.string.failed)
                                },
                            )
                        }
                    }
                },
                onCreate = { title, privacy ->
                    viewModel.createPlaylist(title, privacy, target)
                },
            )
        }

        albumPlaylistTarget?.let { target ->
            PlaylistPickerSheet(
                playlists = playlists,
                loading = playlistsLoading,
                song = target.songs.firstOrNull(),
                headerTitle = target.title,
                onDismiss = { albumPlaylistTarget = null },
                onAdd = { picked ->
                    viewModel.addSongsToPlaylists(picked, target.songs) { added, alreadyThere, failed ->
                        showQueueNotice(
                            when {
                                added > 0 -> resources.getString(R.string.song_added_to_playlist)
                                alreadyThere > 0 && failed == 0 -> resources.getString(R.string.song_already_in_playlist)
                                else -> resources.getString(R.string.failed)
                            },
                        )
                    }
                },
                onCreate = { title, privacy ->
                    viewModel.createPlaylistWithVideoIds(
                        title = title,
                        privacy = privacy,
                        videoIds = target.songs.map { it.videoId },
                        songs = target.songs,
                    )
                },
            )
        }

        // ---- Add to a device playlist / new device playlist ----
        // The sheet above over the offline player's own playlists, for a track
        // that is a file on this device. Nothing here waits on a network, so
        // there is no loading state and the outcome is known on the tap.
        if (offlinePlaylistTarget != null || creatingOfflinePlaylist) {
            val target = offlinePlaylistTarget
            val dismiss = {
                offlinePlaylistTarget = null
                creatingOfflinePlaylist = false
            }
            val choices = remember(offlinePlaylists) {
                offlinePlaylists.map { playlist ->
                    UserPlaylist(
                        playlistId = playlist.id,
                        title = playlist.title,
                        subtitle = resources.getQuantityString(
                            R.plurals.song_count_plural,
                            playlist.songs.size,
                            playlist.songs.size,
                        ),
                        thumbnailUrl = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                            .takeUnless { playlist.isLiked },
                    )
                }
            }
            PlaylistPickerSheet(
                playlists = choices,
                loading = false,
                song = target,
                startCreating = target == null,
                onDismiss = dismiss,
                onAdd = { picked ->
                    target?.let { song ->
                        val result = OfflinePlaylists.add(picked.mapTo(HashSet()) { it.playlistId }, listOf(song))
                        showQueueNotice(
                            when {
                                result.added > 1 -> resources.getQuantityString(
                                    R.plurals.added_to_playlists_notice, result.added, result.added,
                                )
                                result.added == 1 -> resources.getString(R.string.song_added_to_playlist)
                                result.alreadyThere > 0 -> resources.getString(R.string.song_already_in_playlist)
                                else -> resources.getString(R.string.failed)
                            },
                        )
                    }
                },
                onCreate = { title, _ ->
                    OfflinePlaylists.create(title, listOfNotNull(target))
                    if (target != null) showQueueNotice(resources.getString(R.string.song_added_to_playlist))
                },
            )
        }

        // ---- Album / playlist actions ----
        // Opened by holding a card on any tab, or from the release page's own
        // overflow. What a track's long-press menu is to one song, this is to
        // the whole release — the queue rows above all.
        // One body for every frame alike — see songMenuBody.
        val browseMenuBody: @Composable (BrowseTarget) -> Unit = { target ->
            // Every row here closes the menu first: the tracks may still have to
            // be fetched, and leaving the sheet up over a request nothing on it
            // reports on reads as a tap that didn't land.
            val act: ((List<Song>) -> Unit) -> () -> Unit = { action ->
                {
                    browseActions = null
                    withBrowseSongs(target, action)
                }
            }
            val pinnedPlaylists by AppSettings.pinnedPlaylists.collectAsStateWithLifecycle()
            // Device playlists and directories have nowhere on the Library
            // page to be pinned to that would still mean anything off-device.
            val pinnableId = target.browseId?.takeIf {
                target.type == BrowseType.PLAYLIST &&
                    !OfflinePlaylists.isLikedPage(it) &&
                    !it.startsWith(LocalGroups.PREFIX) &&
                    !LocalMadeForYou.isMadeForYouMix(it)
            }
            val artistPictureName = target.title.takeIf {
                target.type == BrowseType.ARTIST &&
                    target.browseId?.let(LocalGroups::isArtist) == true
            }
            // One of the offline player's own playlists, which are the user's
            // to rename and delete — all but Liked, which is the app's.
            val offlineEditable = OfflinePlaylists.get(target.browseId)?.takeUnless { it.isLiked }
            BrowseActionsMenu(
                target = target.copy(
                    playlist = offlineEditable?.let {
                        UserPlaylist(playlistId = it.id, title = it.title, subtitle = "", thumbnailUrl = null)
                    },
                ),
                onRenameInSheet = {
                    browseRenameInSheet = true
                    browseMenuOrigin = null
                },
                startRenaming = browseRenameInSheet,
                onPlayNext = act(playSongsNext),
                onAddToQueue = act(addSongsToQueue),
                onPlay = act { songs ->
                    QueueShuffle.disableForNextQueue()
                    play(songs, 0)
                }.takeIf { target.fromCard },
                onShuffle = act { songs ->
                    // As on a release page: shuffle goes on before the queue
                    // is built, so it is built shuffled rather than played
                    // out of order.
                    QueueShuffle.enableForNextQueue()
                    play(songs, songs.indices.random())
                }.takeIf { target.fromCard },
                onAddToPlaylists = null,
                onOpen = target.browseId
                    ?.takeIf { target.fromCard }
                    ?.let { id ->
                        {
                            browseActions = null
                            viewModel.openDetail(
                                browseId = id,
                                title = target.title,
                                subtitle = target.subtitle,
                                thumbnailUrl = target.thumbnailUrl,
                                type = target.type,
                                initialSongs = target.songs.takeIf {
                                    LocalMadeForYou.isMadeForYouMix(id) || id.startsWith(LocalGroups.PREFIX)
                                }.orEmpty(),
                            )
                        }
                    },
                onShare = null,
                isPinned = pinnableId != null && pinnableId in pinnedPlaylists,
                onTogglePin = pinnableId?.let { id ->
                    {
                        val nowPinned = AppSettings.togglePinnedPlaylist(id)
                        if (!nowPinned && id !in pinnedPlaylists) {
                            Toast.makeText(
                                context,
                                resources.getString(
                                    R.string.pinned_playlist_limit,
                                    AppSettings.MAX_PINNED_PLAYLISTS,
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        browseActions = null
                    }
                },
                onRename = offlineEditable?.let { p ->
                    { name: String ->
                        browseActions = null
                        OfflinePlaylists.rename(p.browseId, name)
                        viewModel.retitleDetail(p.browseId, name.trim())
                    }
                },
                onReorder = offlineEditable?.takeIf { it.songs.size >= 2 && detail?.browseId == it.browseId }?.let { p ->
                    val userPlaylist = UserPlaylist(playlistId = p.browseId, title = p.title, subtitle = "", thumbnailUrl = null)
                    val openReorder: () -> Unit = {
                        browseActions = null
                        reorderTarget = userPlaylist
                        reorderSaving = false
                        reorderEntries = UiState.Loading
                        viewModel.loadPlaylistEntries(userPlaylist) { result ->
                            if (reorderTarget == userPlaylist) {
                                reorderEntries = result.fold(
                                    onSuccess = { UiState.Success(it) },
                                    onFailure = { UiState.Error(it.message ?: resources.getString(R.string.no_tracks_here)) },
                                )
                            }
                        }
                    }
                    openReorder
                },
                onDelete = offlineEditable?.let { p ->
                    {
                        browseActions = null
                        // Its page has nothing left to show; take it away too.
                        if (detail?.browseId == p.browseId) viewModel.closeDetail()
                        OfflinePlaylists.delete(p.browseId)
                    }
                },
                onChooseArtistPicture = artistPictureName?.let { name ->
                    {
                        browseActions = null
                        pendingArtistPictureName = name
                        pickArtistPictureLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    }
                },
                onRemoveArtistPicture = artistPictureName
                    ?.takeIf { LocalArtistPictureStore.hasCustomPicture(it, artistPictures) }
                    ?.let { name ->
                        {
                            browseActions = null
                            viewModel.removeCustomArtistPicture(name)
                        }
                    },
            )
        }
        // In a recompose scope of its own, as the track menu's is.
        Isolated {
            // Rename is a text field and a keyboard, which have no place on a menu
            // floating over the page: the menu hands it on, and the form comes up
            // here on a sheet of its own.
            browseActions?.takeIf { browseRenameInSheet }?.let { target ->
                ModalBottomSheet(
                    onDismissRequest = { browseActions = null },
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    browseMenuBody(target)
                }
            }
            HeldContextMenu(
                item = browseActions,
                held = browseMenuOrigin,
                hazeState = hazeState,
                onDismiss = { browseActions = null },
                // Tapping the lifted card opens it, as a tap on it in the list
                // would have. Not for a Local Music grouping, which has no page.
                onPreviewClick = { target ->
                    target.browseId?.let { id ->
                        browseActions = null
                        viewModel.openDetail(
                            browseId = id,
                            title = target.title,
                            subtitle = target.subtitle,
                            thumbnailUrl = target.thumbnailUrl,
                            type = target.type,
                        )
                    }
                },
            ) { target ->
                browseMenuBody(target)
            }
            // A tap on a ⋯ — the release page's own — hangs the menu off it.
            IosMenuPopover(
                item = browseActions?.takeIf { browseMenuOrigin == null && !browseRenameInSheet },
                anchor = browseMenuAnchor,
                onDismiss = { browseActions = null },
                backdrop = pageBackdrop,
                hazeState = hazeState,
                anchorId = browseMenuAnchorId,
            ) { target ->
                browseMenuBody(target)
            }
            LaunchedEffect(browseActions == null) {
                if (browseActions == null) {
                    browseMenuOrigin = null
                    browseMenuAnchor = null
                    browseMenuAnchorId = 0L
                    browseRenameInSheet = false
                }
            }
        }

        // ---- Welcome (once; under the sign-in WebView it can open) ----
        // There from the first frame, so no way in; on the way out it drops
        // like a dismissed sheet onto the app it was standing in front of.
        AnimatedVisibility(
            visibleState = onboardingShown,
            enter = EnterTransition.None,
            exit = slideOutVertically(
                tween<IntOffset>(durationMillis = 560, easing = OnboardingDismissEasing),
            ) { it },
        ) {
            OnboardingScreen(
                onFinish = {
                    viewModel.loadLibrarySongs()
                    AppSettings.setOnboardingComplete()
                },
            )
        }

        if (songSortMenuOpen) {
            BackHandler { songSortMenuOpen = false }
            FrostedSortMenu(
                hazeState = hazeState,
                selected = songSort,
                // Only a page whose files carry track tags — a local album —
                // has anything to sort by track number.
                offerTrackNumber = (detail?.songs as? UiState.Success)?.data
                    .orEmpty()
                    .any { it.trackNumber != null },
                onSelect = { option ->
                    detail?.browseId?.let { AppSettings.setDetailSongSort(it, option) }
                    songSortMenuOpen = false
                },
                // Flipping the date direction deliberately leaves the menu up:
                // closing it here would cut the arrow's rotation animation off
                // before it played, and the open menu lets the direction flip
                // read against the list reordering behind the frost.
                onFlipDateDirection = {
                    detail?.browseId?.let { browseId ->
                        val next = when (songSort) {
                            SongSort.DATE_ADDED_DESC -> SongSort.DATE_ADDED_ASC
                            SongSort.DATE_ADDED_ASC -> SongSort.DATE_ADDED_DESC
                            else -> SongSort.DATE_ADDED_DESC
                        }
                        AppSettings.setDetailSongSort(browseId, next)
                    }
                },
                onDismiss = { songSortMenuOpen = false },
            )
        }

        val menuFolder = detail?.browseId?.takeIf { it.isDeviceFolder() }
        if (folderMenuOpen && menuFolder != null) {
            BackHandler { folderMenuOpen = false }
            val downloadsFolder = menuFolder == "local:downloads"
            val viewType = folderViewTypeOf(menuFolder)
            FrostedFolderMenu(
                hazeState = hazeState,
                sort = folderSortOf(menuFolder),
                viewType = viewType,
                onSort = { option ->
                    if (downloadsFolder) AppSettings.setDownloadedMusicSort(option)
                    else AppSettings.setLocalMusicSort(option)
                    folderMenuOpen = false
                },
                onToggleViewType = {
                    val next = if (viewType == LibraryViewType.GRID) LibraryViewType.LIST else LibraryViewType.GRID
                    if (downloadsFolder) AppSettings.setDownloadedMusicViewType(next)
                    else AppSettings.setLocalMusicViewType(next)
                    folderMenuOpen = false
                },
                onDismiss = { folderMenuOpen = false },
            )
        }

        if (playlistsSortMenuOpen) {
            BackHandler { playlistsSortMenuOpen = false }
            PlaylistsSortMenuOverlay(
                hazeState = hazeState,
                selected = playlistsSort,
                onSelect = { option ->
                    AppSettings.setPlaylistsSort(option)
                    playlistsSortMenuOpen = false
                },
                onDismiss = { playlistsSortMenuOpen = false },
            )
        }

        if (playlistsMoreMenuOpen) {
            BackHandler { playlistsMoreMenuOpen = false }
            PlaylistsMoreMenuOverlay(
                hazeState = hazeState,
                showReplay = showReplayInPlaylists,
                onToggleShowReplay = { AppSettings.setShowReplayInPlaylists(!showReplayInPlaylists) },
                onCreatePlaylist = { creatingOfflinePlaylist = true },
                onDismiss = { playlistsMoreMenuOpen = false },
            )
        }

        if (artistsSortMenuOpen) {
            BackHandler { artistsSortMenuOpen = false }
            ArtistsSortMenuOverlay(
                hazeState = hazeState,
                selected = artistsSort,
                onSelect = { option ->
                    AppSettings.setArtistsSort(option)
                    artistsSortMenuOpen = false
                },
                onDismiss = { artistsSortMenuOpen = false },
            )
        }

        if (albumsSortMenuOpen) {
            BackHandler { albumsSortMenuOpen = false }
            AlbumsSortMenuOverlay(
                hazeState = hazeState,
                selected = albumsSort,
                onSelect = { option ->
                    AppSettings.setAlbumsSort(option)
                    albumsSortMenuOpen = false
                },
                onDismiss = { albumsSortMenuOpen = false },
            )
        }

        if (albumsMoreMenuOpen) {
            BackHandler { albumsMoreMenuOpen = false }
            val albumPlayableSongs = remember(librarySongs, localYearsByKey, albumsSort) {
                LocalLibraryCatalog.sortAlbums(
                    items = LocalLibraryCatalog.buildAlbumEntries(librarySongs, localYearsByKey),
                    sort = albumsSort,
                ).flatMap { it.group.songs }.distinctBy(LocalLibraryCatalog::songKey)
            }
            AlbumsMoreMenuOverlay(
                hazeState = hazeState,
                viewType = albumsViewType,
                onToggleViewType = {
                    val next = if (albumsViewType == LibraryViewType.GRID) LibraryViewType.LIST else LibraryViewType.GRID
                    AppSettings.setAlbumsViewType(next)
                },
                onPlayAll = {
                    if (albumPlayableSongs.isNotEmpty()) {
                        QueueShuffle.disableForNextQueue()
                        playFrom(albumPlayableSongs, 0, QueueSource(albumsLabel, PlaybackSourceType.BROWSE, "local:all"))
                    }
                },
                onShuffleAll = {
                    if (albumPlayableSongs.isNotEmpty()) {
                        QueueShuffle.enableForNextQueue()
                        playFrom(
                            albumPlayableSongs,
                            albumPlayableSongs.indices.random(),
                            QueueSource(albumsLabel, PlaybackSourceType.BROWSE, "local:all"),
                        )
                    }
                },
                onDismiss = { albumsMoreMenuOpen = false },
            )
        }

        if (songsSortMenuOpen) {
            BackHandler { songsSortMenuOpen = false }
            SongsSortMenuOverlay(
                hazeState = hazeState,
                selected = songsSort,
                onSelect = { option ->
                    AppSettings.setSongsSort(option)
                    songsSortMenuOpen = false
                },
                onDismiss = { songsSortMenuOpen = false },
            )
        }

        if (songsMoreMenuOpen) {
            BackHandler { songsMoreMenuOpen = false }
            val songActionList = remember(librarySongs, songsSort, songsFavouritesOnly, offlineLiked, localPlayCountsByKey) {
                LocalLibraryCatalog.filterAndSortSongs(
                    songs = librarySongs,
                    sort = songsSort,
                    favouritesOnly = songsFavouritesOnly,
                    likedUris = offlineLiked,
                    playsByKey = localPlayCountsByKey,
                )
            }
            SongsMoreMenuOverlay(
                hazeState = hazeState,
                favouritesOnly = songsFavouritesOnly,
                onToggleFavouritesOnly = { AppSettings.setSongsFavouritesOnly(!songsFavouritesOnly) },
                onPlayAll = {
                    if (songActionList.isNotEmpty()) {
                        QueueShuffle.disableForNextQueue()
                        playFrom(songActionList, 0, QueueSource(songsLabel, PlaybackSourceType.BROWSE, "local:all"))
                    }
                },
                onShuffleAll = {
                    if (songActionList.isNotEmpty()) {
                        QueueShuffle.enableForNextQueue()
                        playFrom(
                            songActionList,
                            songActionList.indices.random(),
                            QueueSource(songsLabel, PlaybackSourceType.BROWSE, "local:all"),
                        )
                    }
                },
                onDismiss = { songsMoreMenuOpen = false },
            )
        }

        if (madeForYouSortMenuOpen) {
            BackHandler { madeForYouSortMenuOpen = false }
            MadeForYouSortMenuOverlay(
                hazeState = hazeState,
                selected = madeForYouSort,
                onSelect = { option ->
                    AppSettings.setMadeForYouSort(option)
                    madeForYouSortMenuOpen = false
                },
                onDismiss = { madeForYouSortMenuOpen = false },
            )
        }

        if (madeForYouMoreMenuOpen) {
            BackHandler { madeForYouMoreMenuOpen = false }
            MadeForYouMoreMenuOverlay(
                hazeState = hazeState,
                onRefresh = {
                    viewModel.loadLibrarySongs()
                    viewModel.loadHome(showRefresh = true)
                },
                onOpenReplay = {
                    replayLandingPage = ReplayStoryPage.INTRO
                    navigator.push(AppRoute.Replay)
                },
                onDismiss = { madeForYouMoreMenuOpen = false },
            )
        }

        if (genresSortMenuOpen) {
            BackHandler { genresSortMenuOpen = false }
            GenresSortMenuOverlay(
                hazeState = hazeState,
                selected = genresSort,
                onSelect = { option ->
                    AppSettings.setGenresSort(option)
                    genresSortMenuOpen = false
                },
                onDismiss = { genresSortMenuOpen = false },
            )
        }

        if (foldersSortMenuOpen) {
            BackHandler { foldersSortMenuOpen = false }
            FoldersSortMenuOverlay(
                hazeState = hazeState,
                selected = foldersSort,
                onSelect = { option ->
                    AppSettings.setFoldersSort(option)
                    foldersSortMenuOpen = false
                },
                onDismiss = { foldersSortMenuOpen = false },
            )
        }

        if (showAppLanguage) {
            BackHandler { showAppLanguage = false }
            AppLanguageDialog(
                hazeState = settingsOverlayHazeState,
                onDismiss = { showAppLanguage = false },
            )
        }

        if (showLyricsSources) {
            BackHandler { showLyricsSources = false }
            LyricsSourcesDialog(
                hazeState = settingsOverlayHazeState,
                onDismiss = { showLyricsSources = false },
            )
        }

        if (showTranslationLanguage) {
            BackHandler { showTranslationLanguage = false }
            TranslationLanguageDialog(
                hazeState = settingsOverlayHazeState,
                onDismiss = { showTranslationLanguage = false },
            )
        }

        if (showLibrefmLogin) {
            BackHandler { showLibrefmLogin = false }
            LibrefmSignInHost(
                hazeState = settingsOverlayHazeState,
                onClose = { showLibrefmLogin = false },
            )
        }

        if (showLibrefmEndpoint) {
            BackHandler { showLibrefmEndpoint = false }
            LibrefmEndpointHost(
                hazeState = settingsOverlayHazeState,
                onClose = { showLibrefmEndpoint = false },
            )
        }

        if (showListenBrainzToken) {
            BackHandler { showListenBrainzToken = false }
            ListenBrainzTokenHost(
                hazeState = settingsOverlayHazeState,
                onClose = { showListenBrainzToken = false },
            )
        }

        confirmBitPerfect?.let { mode ->
            ConfirmationAlert(
                hazeState = settingsOverlayHazeState,
                title = stringResource(R.string.bit_perfect_confirm_title),
                description = stringResource(R.string.bit_perfect_confirm_message),
                confirmLabel = stringResource(R.string.enable),
                onConfirm = {
                    AppSettings.setBitPerfectMode(mode)
                    confirmBitPerfect = null
                },
                onDismiss = { confirmBitPerfect = null },
            )
        }

        if (confirmFixedVolume) {
            ConfirmationAlert(
                hazeState = settingsOverlayHazeState,
                title = stringResource(R.string.usb_allow_fixed_volume_confirm_title),
                description = stringResource(R.string.usb_allow_fixed_volume_confirm_message),
                confirmLabel = stringResource(R.string.enable),
                onConfirm = {
                    AppSettings.setUsbAllowFixedVolume(true)
                    confirmFixedVolume = false
                },
                onDismiss = { confirmFixedVolume = false },
            )
        }

        // Over the page and its frosted bars, under nothing but the alerts.
        DacVolumeHud(settingsOverlayHazeState)
    }
    }
}

/** UIKit's sheet curve: leaves at once, settles long — a sheet let go of, not pushed. */
private val OnboardingDismissEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

private fun tween(durationMillis: Int) =
    androidx.compose.animation.core.tween<Float>(durationMillis)

@Composable
private fun LibrarySort.localizedLabel(): String = when (this) {
    LibrarySort.DEFAULT -> stringResource(R.string.sort_default)
    LibrarySort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    LibrarySort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
}

/**
 * The track-list sort menu, styled after the account switcher: a full-screen
 * scrim to catch the dismissal tap, and the options on a frosted panel that
 * blurs the page behind it. Composed here in the main hierarchy rather than
 * as a popup window — which is exactly what lets the haze see the content it
 * is blurring.
 */
@Composable
private fun FrostedSortMenu(
    hazeState: HazeState,
    selected: SongSort,
    offerTrackNumber: Boolean,
    onSelect: (SongSort) -> Unit,
    onFlipDateDirection: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedMenuPanel(hazeState = hazeState, onDismiss = onDismiss) {
        // Date added is one row, Spotify-style: the arrow on it shows
        // the direction — up for newest first, down for oldest — and
        // tapping flips it, the rotation animating the flip. Up is
        // also where a fresh activation lands, newest first being the
        // point of the feature.
        val dateActive = selected == SongSort.DATE_ADDED_ASC ||
            selected == SongSort.DATE_ADDED_DESC
        val reduceMotion = rememberReduceMotion()
        val pace = rememberMotionPace()
        val arrowRotation by animateFloatAsState(
            targetValue = if (selected == SongSort.DATE_ADDED_ASC) 180f else 0f,
            animationSpec = if (reduceMotion) snap() else MornyeMotion.fastSpring(pace),
            label = "dateAddedArrow",
        )
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onFlipDateDirection() }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.sort_date_added_toggle),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (dateActive) {
                Icon(
                    Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.rotate(arrowRotation),
                )
            }
        }
        SongSort.entries
            .filter { it != SongSort.DATE_ADDED_ASC && it != SongSort.DATE_ADDED_DESC }
            .filter { offerTrackNumber || it != SongSort.TRACK_NUMBER }
            .forEach { option ->
                FrostedMenuRow(
                    label = option.localizedLabel(),
                    checked = option == selected,
                    onClick = { onSelect(option) },
                )
            }
    }
}

/**
 * A device folder's menu, off the same button: list or grid for its tabs, then
 * its sort orders — the Files app's arrangement, view first and order under it.
 */
@Composable
private fun FrostedFolderMenu(
    hazeState: HazeState,
    sort: LocalMusicSort,
    viewType: LibraryViewType,
    onSort: (LocalMusicSort) -> Unit,
    onToggleViewType: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedMenuPanel(hazeState = hazeState, onDismiss = onDismiss) {
        val grid = viewType == LibraryViewType.GRID
        FrostedMenuRow(
            label = stringResource(if (grid) R.string.switch_to_list_view else R.string.switch_to_grid_view),
            checked = false,
            onClick = onToggleViewType,
            icon = if (grid) MelodriftIcons.ListView else MelodriftIcons.GridView,
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        LocalMusicSort.entries.forEach { option ->
            FrostedMenuRow(
                label = option.localizedLabel(),
                checked = option == sort,
                onClick = { onSort(option) },
            )
        }
    }
}

/** The scrim and frosted panel both top-bar menus are drawn on. */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun FrostedMenuPanel(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val shape = MaterialTheme.shapes.extraLarge
    MornyeDialogOverlay(
        onDismiss = onDismiss,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = .48f),
        contentAlignment = Alignment.TopEnd,
        overlayKey = "frosted_menu",
        initialScale = MORNYE_MENU_PANEL_INITIAL_SCALE,
        cardTransformOrigin = TransformOrigin(if (isRtl) 0f else 1f, 0f),
    ) { cardModifier ->
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier
                .padding(top = 56.dp, end = 20.dp)
                .then(cardModifier)
                .width(IntrinsicSize.Max)
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.thin(MaterialTheme.colorScheme.surface),
                        )
                    },
                )
                .clickable(onClick = {}),
        ) {
            Column(Modifier.padding(vertical = 8.dp), content = content)
        }
    }
}

/** One option on a frosted menu: its label, and a tick or [icon] at the end. */
@Composable
private fun FrostedMenuRow(
    label: String,
    checked: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (checked) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        } else if (icon != null) {
            Spacer(Modifier.width(16.dp))
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SongSort.localizedLabel(): String = when (this) {
    SongSort.DEFAULT -> stringResource(R.string.sort_default)
    SongSort.TRACK_NUMBER -> stringResource(R.string.sort_track_number)
    SongSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
    SongSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
    SongSort.DATE_ADDED_ASC -> stringResource(R.string.sort_date_added_oldest)
    SongSort.DATE_ADDED_DESC -> stringResource(R.string.sort_date_added)
}

/**
 * Whether this page id is one of the device folders — `local:downloads`,
 * `local:all` and the rest, the pages with Songs / Artists / Albums tabs.
 *
 * Asked rather than `startsWith("local:")` because that prefix covers unlike
 * pages: a folder, one downloaded playlist, and an album or artist grouped out
 * of a folder — the last two plain track listings that want the same chrome
 * every other release page gets. See [Downloads.PLAYLIST_PREFIX] and
 * [LocalGroups.PREFIX] for why they share a namespace at all.
 */
private fun String?.isDeviceFolder(): Boolean =
    this != null && startsWith("local:") &&
        !startsWith(LocalGroups.PREFIX) &&
        !startsWith(OfflinePlaylists.PREFIX) &&
        !startsWith(LocalMadeForYou.PREFIX)

/** `M:SS`/`H:MM:SS`, the same shape [String?.durationMillis] parses back. */
private fun formatDurationText(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/**
 * How far short of the end a seek is allowed to land.
 *
 * Seeking to the final millisecond is indistinguishable from the track running
 * out, so it starts the next song — which is not what anyone dragging to the end
 * of the bar, or tapping the last line of a lyric, is asking for. A second back
 * from the end plays the outro instead.
 */
private const val SEEK_END_GUARD_MS = 1_000L

/**
 * How far a detail page scrolls before its title moves up into the bar.
 *
 * Roughly the height of the sleeve and the credit stacked above the Play pair,
 * so the two titles hand over as the header one leaves rather than sitting on
 * screen together. The bar cross-fades over 220ms, which absorbs the difference
 * between that estimate and a particular page's real header.
 */
private val DETAIL_TITLE_DROP = 320.dp

/**
 * How fast, a second, a mini-player pull has to be moving when the finger
 * lifts to decide open or closed on its own, wherever it got to — see
 * [MiniPlayerPull]. A flick is a whole gesture; only a slow pull is judged by
 * the distance it covered.
 */
private val PLAYER_PULL_FLING_VELOCITY = 400.dp

/** M3's own scrim strength, which the player's dim stands in for. */
private const val PLAYER_SCRIM_ALPHA = 0.32f

/**
 * [content] in a recompose scope of its own, so state read inside it
 * recomposes it alone rather than everything it is written in.
 */
@Composable
private fun Isolated(content: @Composable () -> Unit) = content()

/** Longer than the ⋯ menu's exit, so its panel keeps its frost on the way out. */
private const val SNAPSHOT_RELEASE_DELAY_MS = 400L

/**
 * The player sheet's shape: square, as [RectangleShape] was, but reaching a
 * whole sheet's height above the sheet's top edge.
 *
 * The sheet's Surface clips its content to this shape, and on the way down to
 * the mini player the artwork travels ahead of the sheet carrying it — up
 * above the sheet's top edge, where a plain rectangle cut it off mid-air,
 * leaving only its lower part to arrive in the bar. Nothing else is drawn
 * outside the sheet (its background is transparent and it casts no shadow),
 * so at rest this is the rectangle it replaces.
 */
private object PlayerSheetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, -size.height, size.width, size.height))
}

private const val TAB_HOME = 0
private const val TAB_LIBRARY = 1
private const val TAB_SEARCH = 2

/**
 * Smoothly scroll a LazyList back to the top with eased deceleration.
 *
 * For near lists (≤ FAR_LIST_THRESHOLD items above), animates the full estimated distance then
 * finishes at exactly index 0. For far lists, does a bounded jump near the top first, then
 * animates the remaining short distance — avoiding long-distance scroll inconsistencies.
 */
private suspend fun LazyListState.scrollToTopEased() {
    val firstIndex = this.firstVisibleItemIndex
    val scrollOffset = this.firstVisibleItemScrollOffset
    if (firstIndex == 0 && scrollOffset == 0) return // already at top

    val visibleItems = this.layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return // empty list guard

    val avgHeight: Float = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
    val estimatedDistance: Float = avgHeight * firstIndex + scrollOffset

    if (firstIndex > FAR_LIST_THRESHOLD) {
        // Far list: jump to a bounded index near the top, then animate the remainder.
        val targetIndex = firstIndex - FAR_LIST_THRESHOLD.coerceAtMost(firstIndex)
        this.scrollToItem(targetIndex)
        kotlinx.coroutines.delay(16L) // layout settle after scrollToItem
        val remainingOffset: Float = this.firstVisibleItemScrollOffset.toFloat() +
            visibleItems.getOrNull(0)?.size?.toFloat().orZero()
        if (remainingOffset > 0) {
            this.animateScrollBy(
                value = -remainingOffset,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    } else {
        // Near distance: animate the full estimated distance.
        if (estimatedDistance > 0) {
            this.animateScrollBy(
                value = -estimatedDistance,
                animationSpec = tween(SCROLL_TO_TOP_DURATION_MS, easing = FastOutSlowInEasing),
            )
        }
    }
    // Finish at exactly index 0 with a short settling scroll.
    if (this.firstVisibleItemIndex != 0 || this.firstVisibleItemScrollOffset != 0) {
        this.animateScrollToItem(0)
    }
}

/** Safely converts a nullable Float to non-null, defaulting to 0f for null. */
private fun Float?.orZero(): Float = this ?: 0f

/**
 * [HomeLayoutDialog] with the rows it edits, worked out only while it is open.
 *
 * Its own composable rather than inline in [MelodriftApp], which sits near the
 * JVM's 64 KB method-size limit.
 */
@Composable
private fun HomeLayoutEditorHost(
    state: UiState<List<HomeShelf>>,
    includeTopPicks: Boolean,
    hazeState: HazeState,
    onDismiss: () -> Unit,
) {
    val topPicksTitle = stringResource(R.string.home_section_top_picks)
    val localizedTitles = (state as? UiState.Success)?.data.orEmpty().associate { shelf ->
        shelf.title to localizeShelfTitle(shelf.title)
    }
    val sections = remember(state, includeTopPicks, topPicksTitle, localizedTitles) {
        homeSectionsFor(
            state = state,
            topPicksTitle = topPicksTitle,
            localizedTitles = localizedTitles,
            includeTopPicks = includeTopPicks,
        )
    }
    BackHandler(onBack = onDismiss)
    HomeLayoutDialog(sections = sections, hazeState = hazeState, onDismiss = onDismiss)
}

/**
 * The Home rows as the feed would draw them, for [HomeLayoutDialog].
 */
private fun homeSectionsFor(
    state: UiState<List<HomeShelf>>,
    topPicksTitle: String,
    localizedTitles: Map<String, String>,
    includeTopPicks: Boolean,
): List<HomeSectionPref> = buildList {
    if (includeTopPicks) add(HomeSectionPref(HomeLayout.TOP_PICKS, topPicksTitle))
    val shelves = (state as? UiState.Success)?.data.orEmpty()
    shelves.forEach { shelf ->
        val key = HomeLayout.keyForShelf(shelf.title, "Recents")
        add(HomeSectionPref(key, localizedTitles[shelf.title] ?: shelf.title))
    }
}.distinctBy { it.key }
