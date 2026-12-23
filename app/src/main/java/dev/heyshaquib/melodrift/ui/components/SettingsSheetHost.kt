package dev.heyshaquib.melodrift.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.profile.LocalProfile
import dev.heyshaquib.melodrift.data.profile.ProfileSnapshot
import dev.heyshaquib.melodrift.data.profile.ProfileTrackStat
import dev.heyshaquib.melodrift.data.settings.BitPerfectMode
import dev.heyshaquib.melodrift.playback.PlaybackPosition
import dev.heyshaquib.melodrift.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import dev.heyshaquib.melodrift.ui.components.backdrop.backdrops.snapshotBackdropSource
import dev.heyshaquib.melodrift.ui.icons.SfIcons
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.PROGRESS_VISIBILITY_THRESHOLD
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion
import dev.heyshaquib.melodrift.ui.motion.sanitizeMotionPace
import dev.heyshaquib.melodrift.ui.navigation.AppRoute
import dev.heyshaquib.melodrift.ui.navigation.RouteEntry
import dev.heyshaquib.melodrift.ui.profile.ProfileEditScreen
import dev.heyshaquib.melodrift.ui.profile.ProfileScreen
import dev.heyshaquib.melodrift.ui.screens.EqualizerPresetPage
import dev.heyshaquib.melodrift.ui.screens.EqualizerScreen
import dev.heyshaquib.melodrift.ui.screens.SettingsAboutPage
import dev.heyshaquib.melodrift.ui.screens.SettingsCategory
import dev.heyshaquib.melodrift.ui.screens.SettingsChoiceKind
import dev.heyshaquib.melodrift.ui.screens.SettingsChoicePage
import dev.heyshaquib.melodrift.ui.screens.SettingsScreen
import dev.heyshaquib.melodrift.ui.screens.SettingsSurfaceTheme
import dev.heyshaquib.melodrift.ui.screens.settingsCanvasColor
import dev.heyshaquib.melodrift.ui.theme.stableStatusBarInsets
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.PI

/** Top gap between status bar and Option 1B Settings sheet edge. */
private val SETTINGS_SHEET_TOP_GAP = 10.dp
private val SETTINGS_SHEET_CORNER_RADIUS = 38.dp
private val SETTINGS_SHEET_RIM_WIDTH = 0.5.dp
private val SETTINGS_SHEET_BAR_TOP_INSET = 14.dp
private val SETTINGS_SHEET_BAR_HEIGHT = 52.dp
private val SETTINGS_SHEET_CONTENT_GAP = 6.dp
private val SETTINGS_SHEET_DISMISS_DRAG = 140.dp
private val SETTINGS_SHEET_DISMISS_VELOCITY = 900.dp
private const val PREDICTIVE_BACK_ROOT_MAX_DROP = 0.25f
private const val SETTINGS_SHEET_DISMISS_VISIBILITY_THRESHOLD = 0.001f

/** Whether [AppRoute] renders inside the Settings sheet stack when Settings is on the back stack. */
fun AppRoute.isSettingsSheetContentRoute(): Boolean =
    this == AppRoute.Settings ||
        this is AppRoute.SettingsSection ||
        this is AppRoute.SettingsChoice ||
        this == AppRoute.SettingsAbout ||
        this == AppRoute.Equalizer ||
        this == AppRoute.EqualizerPresets ||
        this == AppRoute.Profile ||
        this == AppRoute.ProfileEdit

@Immutable
data class SettingsSheetPartition(
    /** Stack entries owned by the open Settings sheet (`Settings` .. top), empty when closed/stepped aside. */
    val sheetStack: List<RouteEntry>,
    /** Highest stack entry belonging to the underlay beneath the Settings sheet, if any. */
    val underlayEntry: RouteEntry?,
    /** Index in `detailStack` belonging to the underlay beneath Settings, if any. */
    val underlayDetailIndex: Int?,
) {
    val isOpen: Boolean get() = sheetStack.isNotEmpty()
}

/**
 * Splits [entries] into the Settings sheet slice (`AppRoute.Settings` .. [visibleEntry])
 * and the underlying destination that should stay visible & scaled behind it.
 */
fun partitionSettingsStack(
    entries: List<RouteEntry>,
    detailCount: Int,
    visibleEntry: RouteEntry?,
): SettingsSheetPartition {
    val settingsStart = entries.indexOfLast { it.route == AppRoute.Settings }
    if (settingsStart < 0 || visibleEntry == null) {
        return SettingsSheetPartition(emptyList(), visibleEntry, null)
    }
    val visibleIdx = entries.indexOfFirst { it.id == visibleEntry.id }
    if (visibleIdx < settingsStart) {
        return SettingsSheetPartition(emptyList(), visibleEntry, null)
    }
    val slice = entries.subList(settingsStart, visibleIdx + 1).toList()
    if (!slice.all { it.route.isSettingsSheetContentRoute() }) {
        return SettingsSheetPartition(emptyList(), visibleEntry, null)
    }
    val settingsRoot = entries[settingsStart]
    val belowEntry = entries.getOrNull(settingsStart - 1)
    val belowDetailDepth = belowEntry?.detailDepth ?: 0
    val detailAboveBelow = detailCount > belowDetailDepth && settingsRoot.detailDepth > belowDetailDepth
    val underlayDetailIndex = if (detailAboveBelow) {
        (settingsRoot.detailDepth - 1).coerceIn(0, detailCount - 1)
    } else {
        null
    }
    val underlayEntry = if (underlayDetailIndex == null) belowEntry else null
    return SettingsSheetPartition(
        sheetStack = slice,
        underlayEntry = underlayEntry,
        underlayDetailIndex = underlayDetailIndex,
    )
}

/** Maps Android predictive-back progress (`0..1`) on Settings root to open fraction (`1.0 -> 0.75`). */
fun computePredictiveBackPreviewFraction(progress: Float): Float {
    val clamped = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    return 1f - clamped * PREDICTIVE_BACK_ROOT_MAX_DROP
}

/** Whether a downward drag release should dismiss the Settings sheet cleanly. */
fun shouldDismissSettingsDrag(
    dragOffsetPx: Float,
    availableTravelPx: Float,
    velocityYPxPerSec: Float,
    thresholdPx: Float,
    velocityThresholdPx: Float,
): Boolean {
    if (velocityYPxPerSec < -velocityThresholdPx * 0.55f) return false
    if (velocityYPxPerSec > velocityThresholdPx && dragOffsetPx > 0f) return true
    val effectiveThreshold = minOf(thresholdPx, availableTravelPx * 0.28f)
    return dragOffsetPx >= effectiveThreshold
}

/**
 * Converts downward release velocity (`px/s`) into normalized `openProgress` unit velocity (`1/s`)
 * for [MornyeMotion.standardSpring] closing toward `0f`, clamped against offscreen overshoot.
 */
fun computeDismissInitialVelocity(
    velocityYPxPerSec: Float,
    availableTravelPx: Float,
    startOpenFraction: Float,
    pace: Float,
): Float {
    if (!velocityYPxPerSec.isFinite() ||
        !availableTravelPx.isFinite() ||
        !startOpenFraction.isFinite() ||
        availableTravelPx <= 0f ||
        startOpenFraction <= 0f ||
        velocityYPxPerSec <= 0f
    ) {
        return 0f
    }
    val rawUnitVelocity = -(velocityYPxPerSec / availableTravelPx)
    val safePace = sanitizeMotionPace(pace)
    val omega = (2.0 * PI / (MornyeMotion.STANDARD.durationMs / 1000.0)).toFloat() * safePace
    val monotonicFloor = -omega * startOpenFraction.coerceIn(0f, 1f)
    return rawUnitVelocity.coerceIn(monotonicFloor, 0f)
}

/** Human-readable bar title for any route rendered in the Settings / Equalizer / Profile family. */
@Composable
fun settingsRouteTitle(route: AppRoute): String = when (route) {
    AppRoute.Settings -> stringResource(R.string.settings)
    AppRoute.SettingsAbout -> stringResource(R.string.about_and_licenses)
    AppRoute.Equalizer -> stringResource(R.string.equalizer)
    AppRoute.EqualizerPresets -> stringResource(R.string.equalizer_preset)
    AppRoute.Profile -> stringResource(R.string.profile_title)
    AppRoute.ProfileEdit -> stringResource(R.string.profile_edit_action)
    is AppRoute.SettingsSection -> stringResource(route.category.title)
    is AppRoute.SettingsChoice -> stringResource(route.choice.title)
    else -> ""
}

/** Shared body renderer for Settings, Equalizer, and Profile routes across the sheet and standalone stack. */
@Composable
internal fun SettingsFamilyRouteContent(
    route: AppRoute,
    contentPadding: PaddingValues,
    darkOverlayTheme: Boolean,
    profile: LocalProfile,
    profileSnapshot: ProfileSnapshot,
    profileLoading: Boolean,
    profileListState: LazyListState,
    windowWidth: Dp,
    playerSong: Song?,
    isPlaying: Boolean,
    playbackPosition: PlaybackPosition,
    playbackDurationMs: Long,
    onOpenSection: (SettingsCategory) -> Unit,
    onOpenChoice: (SettingsChoiceKind) -> Unit,
    onOpenProfile: () -> Unit,
    onEditProfile: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenEqualizerPresets: () -> Unit,
    onOpenReplay: () -> Unit,
    onShareProfile: () -> Unit,
    onOpenAbout: () -> Unit,
    onAppLanguage: () -> Unit,
    onLyricsSources: () -> Unit = {},
    onTranslationLanguage: () -> Unit = {},
    onOpenLibrefmLogin: () -> Unit = {},
    onOpenLibrefmEndpoint: () -> Unit = {},
    onOpenListenBrainzLogin: () -> Unit = {},
    onCustomizeHome: () -> Unit,
    onConfirmBitPerfect: (BitPerfectMode) -> Unit,
    onConfirmFixedVolume: () -> Unit,
    onOpenArtist: (id: String?, name: String, art: String?) -> Unit,
    onOpenAlbum: (id: String?, title: String, artist: String, art: String?) -> Unit,
    onPlayTrack: (ProfileTrackStat) -> Unit,
    onRescanLocalMusic: () -> Unit,
    onPopRoute: () -> Unit,
    onRegisterProfileEditCloseHandler: ((() -> Unit)?) -> Unit,
) {
    when {
        route == AppRoute.Settings || route is AppRoute.SettingsSection -> {
            SettingsScreen(
                section = (route as? AppRoute.SettingsSection)?.category,
                onOpenSection = onOpenSection,
                onOpenChoice = onOpenChoice,
                profile = profile,
                profileSnapshot = profileSnapshot,
                onOpenProfile = onOpenProfile,
                windowWidth = windowWidth,
                onEqualizer = onOpenEqualizer,
                onOpenReplay = onOpenReplay,
                onAppLanguage = onAppLanguage,
                onLyricsSources = onLyricsSources,
                onTranslationLanguage = onTranslationLanguage,
                onOpenLibrefmLogin = onOpenLibrefmLogin,
                onOpenLibrefmEndpoint = onOpenLibrefmEndpoint,
                onOpenListenBrainzLogin = onOpenListenBrainzLogin,
                onOpenAbout = onOpenAbout,
                onCustomizeHome = onCustomizeHome,
                onConfirmBitPerfect = onConfirmBitPerfect,
                onConfirmFixedVolume = onConfirmFixedVolume,
                contentPadding = contentPadding,
                onRescanLocalMusic = onRescanLocalMusic,
            )
        }

        route is AppRoute.SettingsChoice -> {
            SettingsChoicePage(
                choice = route.choice,
                onChosen = onPopRoute,
                onConfirmBitPerfect = onConfirmBitPerfect,
                contentPadding = contentPadding,
            )
        }

        route == AppRoute.SettingsAbout -> {
            SettingsAboutPage(contentPadding = contentPadding)
        }

        route == AppRoute.Equalizer -> {
            EqualizerScreen(
                contentPadding = contentPadding,
                onOpenPresets = onOpenEqualizerPresets,
            )
        }

        route == AppRoute.EqualizerPresets -> {
            EqualizerPresetPage(
                onChosen = onPopRoute,
                contentPadding = contentPadding,
            )
        }

        route == AppRoute.Profile -> {
            val profileBody: @Composable () -> Unit = {
                ProfileScreen(
                    profile = profile,
                    snapshot = profileSnapshot,
                    loading = profileLoading,
                    playerSong = playerSong,
                    isPlaying = isPlaying,
                    playbackPosition = playbackPosition,
                    playbackDurationMs = playbackDurationMs,
                    listState = profileListState,
                    contentPadding = contentPadding,
                    onEditProfile = onEditProfile,
                    onOpenArtist = onOpenArtist,
                    onOpenAlbum = onOpenAlbum,
                    onPlayTrack = onPlayTrack,
                    onOpenReplay = onOpenReplay,
                    onShareProfile = onShareProfile,
                )
            }
            if (darkOverlayTheme) {
                SettingsSurfaceTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        profileBody()
                    }
                }
            } else {
                profileBody()
            }
        }

        route == AppRoute.ProfileEdit -> {
            val editBody: @Composable () -> Unit = {
                ProfileEditScreen(
                    profile = profile,
                    contentPadding = contentPadding,
                    onRegisterCloseHandler = onRegisterProfileEditCloseHandler,
                    onClose = onPopRoute,
                )
            }
            if (darkOverlayTheme) {
                SettingsSurfaceTheme {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        editBody()
                    }
                }
            } else {
                editBody()
            }
        }
    }
}

/**
 * Option 1B iOS-style floating Settings modal sheet rising from bottom to `statusBar + 10.dp`,
 * coordinated with [OverlayUnderlayContainer] depth scaling and Option 2A Android Predictive Back.
 */
@Composable
fun SettingsSheetHost(
    partition: SettingsSheetPartition,
    pageStates: SaveableStateHolder,
    hasBlockingChildOverlay: Boolean,
    bottomPadding: Dp,
    onDepthChanged: (Float) -> Unit,
    onDismissAll: (rootEntryId: Long) -> Unit,
    onPopWithinSheet: () -> Unit,
    onBackPressedOverride: (() -> Unit)?,
    renderRoute: @Composable (route: AppRoute, sheetContentPadding: PaddingValues) -> Unit,
    hazeState: HazeState = remember { HazeState() },
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val reduceMotion = rememberReduceMotion()
    val pace = rememberMotionPace()
    val frameDurationMs = rememberFrameDurationMs()

    var mountedStack by remember { mutableStateOf<List<RouteEntry>>(emptyList()) }
    var visualEntry by remember { mutableStateOf<RouteEntry?>(null) }
    var dismissing by remember { mutableStateOf(false) }

    val openProgress = remember { Animatable(0f) }
    val predictiveDrop = remember { Animatable(0f) }
    val dragFraction = remember { Animatable(0f) }

    // Synchronize navigation stack slices cleanly while preserving closing transition state.
    LaunchedEffect(partition.isOpen, partition.sheetStack) {
        if (partition.isOpen) {
            val openingFromClosed = mountedStack.isEmpty() || dismissing
            dismissing = false
            mountedStack = partition.sheetStack
            if (openingFromClosed) {
                predictiveDrop.snapTo(0f)
                dragFraction.snapTo(0f)
                if (reduceMotion) {
                    openProgress.snapTo(1f)
                } else {
                    awaitSteadyTransitionStart(frameDurationMs = frameDurationMs)
                    openProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = MornyeMotion.slowSpring(
                            pace = pace,
                            visibilityThreshold = PROGRESS_VISIBILITY_THRESHOLD,
                        ),
                    )
                }
            }
        } else if (!dismissing && mountedStack.isNotEmpty()) {
            // Covered externally (e.g., Profile -> Replay/Album or external tab clear): step aside cleanly.
            mountedStack = emptyList()
            visualEntry = null
            predictiveDrop.snapTo(0f)
            dragFraction.snapTo(0f)
            openProgress.snapTo(0f)
        }
    }

    val sheetMounted = mountedStack.isNotEmpty()
    val readEffectiveOpen = remember(openProgress, predictiveDrop, dragFraction) {
        {
            (openProgress.value *
                computePredictiveBackPreviewFraction(predictiveDrop.value) *
                (1f - dragFraction.value))
                .coerceIn(0f, 1f)
        }
    }
    val underlayController = LocalOverlayUnderlayController.current
    val currentOnDepthChanged by rememberUpdatedState(onDepthChanged)
    val currentOnDismissAll by rememberUpdatedState(onDismissAll)
    val currentReduceMotion by rememberUpdatedState(reduceMotion)
    val currentPace by rememberUpdatedState(pace)
    var currentAvailableTravelPx by remember { mutableFloatStateOf(1f) }

    val isTransitionInFlight: () -> Boolean = {
        sheetMounted &&
            (openProgress.isRunning || predictiveDrop.value > 0f || dragFraction.value > 0f || dismissing)
    }

    LaunchedEffect(underlayController, sheetMounted) {
        if (!sheetMounted) {
            underlayController?.remove("settings_sheet")
            currentOnDepthChanged(0f)
            return@LaunchedEffect
        }
        underlayController?.update(
            key = "settings_sheet",
            depth = 0f,
            transitionActive = isTransitionInFlight(),
            depthProvider = readEffectiveOpen,
        )
        snapshotFlow { isTransitionInFlight() }
            .distinctUntilChanged()
            .collect { active ->
                underlayController?.update(
                    key = "settings_sheet",
                    depth = 0f,
                    transitionActive = active,
                    depthProvider = readEffectiveOpen,
                )
            }
    }
    LaunchedEffect(sheetMounted) {
        if (!sheetMounted) {
            currentOnDepthChanged(0f)
            return@LaunchedEffect
        }
        snapshotFlow { readEffectiveOpen() > 0.2f }
            .distinctUntilChanged()
            .collect { covered ->
                currentOnDepthChanged(if (covered) 1f else 0f)
            }
    }
    DisposableEffect(underlayController) {
        onDispose {
            underlayController?.remove("settings_sheet")
            currentOnDepthChanged(0f)
        }
    }

    val dismissSheet: (velocityYPxPerSec: Float) -> Unit = { velocityYPxPerSec ->
        val rootId = mountedStack.firstOrNull()?.id
        if (rootId != null && !dismissing) {
            val startFraction = readEffectiveOpen()
            dismissing = true
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                openProgress.snapTo(startFraction)
                predictiveDrop.snapTo(0f)
                dragFraction.snapTo(0f)
                if (!currentReduceMotion && startFraction > 0.01f) {
                    val initialVelocity = computeDismissInitialVelocity(
                        velocityYPxPerSec = velocityYPxPerSec,
                        availableTravelPx = currentAvailableTravelPx,
                        startOpenFraction = startFraction,
                        pace = currentPace,
                    )
                    openProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = MornyeMotion.standardSpring(
                            pace = currentPace,
                            visibilityThreshold = SETTINGS_SHEET_DISMISS_VISIBILITY_THRESHOLD,
                        ),
                        initialVelocity = initialVelocity,
                    )
                } else {
                    openProgress.snapTo(0f)
                }
                currentOnDismissAll(rootId)
                mountedStack = emptyList()
                visualEntry = null
                dismissing = false
            }
        }
    }

    // Sub-page step back (used by header back button and non-scrubbable ProfileEdit intercept).
    val handleSubpageBack: () -> Unit = {
        if (mountedStack.size > 1) {
            if (onBackPressedOverride != null) {
                onBackPressedOverride()
            } else {
                onPopWithinSheet()
            }
        } else {
            dismissSheet(0f)
        }
    }

    // Option 2A: Predictive Back preview (`25%` drop) when on Settings root.
    PredictiveBackHandler(
        enabled = sheetMounted && !dismissing && mountedStack.size == 1 && !hasBlockingChildOverlay,
    ) { backEvents: Flow<BackEventCompat> ->
        if (reduceMotion) {
            backEvents.collect { }
            dismissSheet(0f)
            return@PredictiveBackHandler
        }
        try {
            backEvents.collect { event ->
                predictiveDrop.snapTo(event.progress.coerceIn(0f, 1f))
            }
            dismissSheet(0f)
        } catch (e: CancellationException) {
            if (predictiveDrop.value > 0f) {
                scope.launch {
                    predictiveDrop.animateTo(
                        targetValue = 0f,
                        animationSpec = MornyeMotion.standardSpring(
                            pace = pace,
                            visibilityThreshold = PROGRESS_VISIBILITY_THRESHOLD,
                        ),
                    )
                }
            }
            throw e
        }
    }

    if (!sheetMounted) return

    val statusBarTopDp = stableStatusBarInsets().asPaddingValues().calculateTopPadding()
    val sheetTopMargin = statusBarTopDp + SETTINGS_SHEET_TOP_GAP
    val sheetContentPadding = PaddingValues(
        top = SETTINGS_SHEET_BAR_TOP_INSET + SETTINGS_SHEET_BAR_HEIGHT + SETTINGS_SHEET_CONTENT_GAP,
        bottom = bottomPadding,
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(sheetMounted) {
                // Consume background taps while open; tapping the top gap above the sheet dismisses it.
                detectTapGestures { offset ->
                    val topThresholdPx = with(density) { sheetTopMargin.toPx() }
                    if (offset.y <= topThresholdPx + 24f) {
                        dismissSheet(0f)
                    }
                }
            },
    ) {
        val sheetTopMarginPx = with(density) { sheetTopMargin.toPx() }
        val availableTravelPx = (constraints.maxHeight.toFloat() - sheetTopMarginPx).coerceAtLeast(1f)
        currentAvailableTravelPx = availableTravelPx
        val dismissThresholdPx = with(density) { SETTINGS_SHEET_DISMISS_DRAG.toPx() }
        val dismissVelocityPx = with(density) { SETTINGS_SHEET_DISMISS_VELOCITY.toPx() }

        val snapDragFraction: (Float) -> Unit = { next ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                dragFraction.snapTo(next)
            }
        }

        val settleDragRelease: suspend (Float) -> Unit = { velocityY ->
            val currentDragPx = dragFraction.value * availableTravelPx
            if (shouldDismissSettingsDrag(currentDragPx, availableTravelPx, velocityY, dismissThresholdPx, dismissVelocityPx)) {
                dismissSheet(velocityY)
            } else if (reduceMotion) {
                dragFraction.snapTo(0f)
            } else {
                dragFraction.animateTo(
                    targetValue = 0f,
                    animationSpec = MornyeMotion.landingSpring(
                        pace = pace,
                        visibilityThreshold = PROGRESS_VISIBILITY_THRESHOLD,
                    ),
                )
            }
        }
        val currentSnapDragFraction by rememberUpdatedState(snapDragFraction)
        val currentSettleDragRelease by rememberUpdatedState(settleDragRelease)

        val sheetNestedScroll = remember(availableTravelPx) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val currentDrag = dragFraction.value
                    if (dismissing || currentDrag <= 0f || source != NestedScrollSource.UserInput) {
                        return Offset.Zero
                    }
                    val nextFraction = (currentDrag + available.y / availableTravelPx).coerceIn(0f, 1f)
                    val deltaFraction = nextFraction - currentDrag
                    if (deltaFraction == 0f) return Offset.Zero
                    currentSnapDragFraction(nextFraction)
                    return Offset(0f, deltaFraction * availableTravelPx)
                }

                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (dismissing || source != NestedScrollSource.UserInput) return Offset.Zero
                    if (available.y > 0f && consumed.y == 0f) {
                        val currentDrag = dragFraction.value
                        val nextFraction = (currentDrag + available.y / availableTravelPx).coerceIn(0f, 1f)
                        val deltaFraction = nextFraction - currentDrag
                        if (deltaFraction == 0f) return Offset.Zero
                        currentSnapDragFraction(nextFraction)
                        return Offset(0f, deltaFraction * availableTravelPx)
                    }
                    return Offset.Zero
                }

                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (dragFraction.value <= 0f || dismissing) return Velocity.Zero
                    currentSettleDragRelease(available.y)
                    return available
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    if (dragFraction.value > 0f && !dismissing) {
                        currentSettleDragRelease(available.y)
                    }
                    return Velocity.Zero
                }
            }
        }

        val activeEntry = visualEntry?.takeIf { e -> mountedStack.any { it.id == e.id } } ?: mountedStack.last()
        val sheetShape = remember {
            RoundedCornerShape(
                topStart = SETTINGS_SHEET_CORNER_RADIUS,
                topEnd = SETTINGS_SHEET_CORNER_RADIUS,
            )
        }
        val sheetBackdrop = rememberSnapshotBackdrop()
        DisposableEffect(sheetBackdrop) {
            onDispose { sheetBackdrop.release() }
        }

        SettingsSurfaceTheme {
            val canvasColor = settingsCanvasColor(MaterialTheme.colorScheme)
            val isDarkSheet = canvasColor.luminance() < 0.5f
            val rimColor = if (isDarkSheet) {
                Color.White.copy(alpha = 0.16f)
            } else {
                Color.White.copy(alpha = 0.65f)
            }
            val rimBrush = remember(rimColor) {
                Brush.verticalGradient(
                    0f to rimColor,
                    0.09f to rimColor.copy(alpha = 0.04f),
                    0.22f to Color.Transparent,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = sheetTopMargin)
                    .graphicsLayer {
                        val effective = readEffectiveOpen()
                        translationY = (1f - effective) * availableTravelPx
                        alpha = if (effective > SETTINGS_SHEET_DISMISS_VISIBILITY_THRESHOLD) 1f else 0f
                    }
                    .clip(sheetShape)
                    .background(canvasColor)
                    .border(width = SETTINGS_SHEET_RIM_WIDTH, brush = rimBrush, shape = sheetShape)
                    .nestedScroll(sheetNestedScroll),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .snapshotBackdropSource(sheetBackdrop, floor = canvasColor)
                        .hazeSource(hazeState)
                        .background(canvasColor),
                ) {
                    CupertinoSlideNavHost(
                        stack = mountedStack,
                        itemKey = { it.id },
                        canInteractivePop = { entry ->
                            !dismissing && !hasBlockingChildOverlay && entry.route != AppRoute.ProfileEdit
                        },
                        canBackPop = !dismissing && !hasBlockingChildOverlay && mountedStack.size > 1,
                        underlayPauseKey = "settings_sheet_slide",
                        onBackAttempt = handleSubpageBack,
                        onVisualTopChanged = { visualEntry = it },
                        pageBackground = { canvasColor },
                    ) { entry ->
                        pageStates.SaveableStateProvider("route:${entry.id}") {
                            renderRoute(entry.route, sheetContentPadding)
                        }
                    }
                }

                CompositionLocalProvider(LocalAppBackdrop provides sheetBackdrop) {
                    SettingsSheetTopBar(
                        activeRoute = activeEntry.route,
                        isRoot = activeEntry.route == AppRoute.Settings && activeEntry.id == mountedStack.firstOrNull()?.id,
                        canvasColor = canvasColor,
                        hazeState = hazeState,
                        reduceMotion = reduceMotion,
                        pace = pace,
                        onBack = handleSubpageBack,
                        onClose = { dismissSheet(0f) },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { deltaY ->
                                    if (!dismissing) {
                                        val next = (dragFraction.value + deltaY / availableTravelPx).coerceIn(0f, 1f)
                                        currentSnapDragFraction(next)
                                    }
                                },
                                onDragStopped = { velocityY ->
                                    if (!dismissing && dragFraction.value > 0f) {
                                        scope.launch { currentSettleDragRelease(velocityY) }
                                    }
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSheetTopBar(
    activeRoute: AppRoute,
    isRoot: Boolean,
    canvasColor: Color,
    hazeState: HazeState,
    reduceMotion: Boolean,
    pace: Float,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fadeHeight = SETTINGS_SHEET_BAR_TOP_INSET + SETTINGS_SHEET_BAR_HEIGHT + 16.dp
    val fadeBrush = remember(canvasColor) {
        Brush.verticalGradient(
            0f to canvasColor,
            0.70f to canvasColor.copy(alpha = 0.88f),
            1f to Color.Transparent,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(fadeHeight)
            .background(fadeBrush),
    ) {
        // Subtle iOS grabber capsule inside the top edge.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
                .size(width = 36.dp, height = 4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.24f)),
        )

        AnimatedContent(
            targetState = activeRoute to isRoot,
            contentKey = { (route, root) -> "${route::class.simpleName}:$root:${settingsRouteTitleIfKey(route)}" },
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    fadeIn(MornyeMotion.effectsFastSpring(pace)) togetherWith
                        fadeOut(MornyeMotion.effectsFastSpring(pace))
                }
            },
            label = "settings_sheet_topbar",
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = SETTINGS_SHEET_BAR_TOP_INSET)
                .height(SETTINGS_SHEET_BAR_HEIGHT),
        ) { (route, root) ->
            val title = settingsRouteTitle(route)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
            ) {
                if (root) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            letterSpacing = (-0.4).sp,
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(end = 56.dp),
                    )
                    ArtworkCircleAction(
                        icon = SfIcons.Close,
                        contentDescription = stringResource(R.string.close),
                        onClick = onClose,
                        hazeState = hazeState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                } else {
                    ArtworkCircleAction(
                        icon = SfIcons.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        onClick = onBack,
                        hazeState = hazeState,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .padding(horizontal = 56.dp),
                    )
                }
            }
        }
    }
}

private fun settingsRouteTitleIfKey(route: AppRoute): String = when (route) {
    is AppRoute.SettingsSection -> route.category.name
    is AppRoute.SettingsChoice -> route.choice.name
    else -> ""
}
