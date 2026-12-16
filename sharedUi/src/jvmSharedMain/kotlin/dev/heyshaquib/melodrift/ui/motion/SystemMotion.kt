package dev.heyshaquib.melodrift.ui.motion

import androidx.compose.runtime.Composable

/**
 * Whether OS-level animations are disabled (Android Developer Options'
 * `ANIMATOR_DURATION_SCALE == 0`). When true, [rememberReduceMotion] snaps
 * app transitions cleanly even if in-app "Reduce animation" is turned off.
 */
@Composable
expect fun rememberSystemAnimatorDisabled(): Boolean
