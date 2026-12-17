package dev.heyshaquib.melodrift.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.heyshaquib.melodrift.R

internal data class CreditEntry(
    val title: String,
    val detail: String,
)

internal val OPEN_SOURCE_CREDITS = listOf(
    CreditEntry(
        title = "BitChord (kushagrasinghx)",
        detail = "Upstream project, frosted UI, and hi-res audio architecture · GPL-3.0",
    ),
    CreditEntry(
        title = "Mornye (zarzet)",
        detail = "Bit-perfect USB & AAudio exclusive audio and local listener profile · LGPL-3.0",
    ),
    CreditEntry(
        title = "Orchard (SFG545)",
        detail = "Audio analysis, Automix planner & spectrogram frontends · AGPL-3.0 / GPL-3.0",
    ),
    CreditEntry(
        title = "librempeg / FFmpeg (libffmpegJNI)",
        detail = "Local AC-4, ALAC, FLAC, and audio decoding via Media3 extension · GPL-3.0",
    ),
    CreditEntry(
        title = "DST Decoder (Peter Ross / DSD-Nexus)",
        detail = "Native DSD DST decoding library · LGPL-2.1-or-later",
    ),
    CreditEntry(
        title = "ONNX Runtime 1.28.0 & Automix Models",
        detail = "Stripped ONNX Runtime (MIT) with bundled Beat This! (MIT) & open-unmix models",
    ),
    CreditEntry(
        title = "Signalsmith Stretch 1.3.2 & Linear 0.6.6",
        detail = "Native time-stretching and STFT loop mixing · MIT",
    ),
    CreditEntry(
        title = "Oboe 1.11.0 & libusb 1.0.27",
        detail = "AAudio exclusive output (Apache-2.0) & USB host transport (LGPL-2.1-or-later)",
    ),
    CreditEntry(
        title = "AndroidX, Media3 1.11.0, Room 2.8.4 & Coil 3.0.4",
        detail = "Jetpack Compose, Media3 playback & transformer, Room, and SVG artwork · Apache-2.0",
    ),
    CreditEntry(
        title = "WorkManager 2.10.1 & Security Crypto 1.1.0",
        detail = "Constrained scrobble outbox retry & EncryptedSharedPreferences storage · Apache-2.0",
    ),
    CreditEntry(
        title = "OkHttp, Ktor 3.5.2 & Jsoup 1.22.2",
        detail = "Bounded HTTPS transport & HTML lyrics extraction (Apache-2.0 / MIT)",
    ),
    CreditEntry(
        title = "Glass UI, Icons & Motion Components",
        detail = "Kyant0/backdrop v2.0.0, Haze 1.3.1 & FloatingTabBar v1.0.1 (Apache-2.0); liquid_glass_easy (MIT); Echo-Music & Convx (GPL-3.0); Jetpack SF Symbols 1.1.1",
    ),
    CreditEntry(
        title = "Bundled Typefaces",
        detail = "Vazirmatn (SIL OFL-1.1) · SF Pro Display (Apple Inc., carried from upstream BitChord)",
    ),
)

/** Displays Melodrift's notice, GPL-3.0 license, and open-source attributions. */
@Composable
internal fun AboutLicensesDialog(version: String, onDismiss: () -> Unit) {
    val scrollState = rememberScrollState()
    val onSurface = MaterialTheme.colorScheme.onSurface

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .mornyeDialogCardEntrance(overlayKey = "about_licenses_dialog")
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(min = ALERT_WIDTH, max = 340.dp)
                .clip(RoundedCornerShape(ALERT_CORNER))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = stringResource(R.string.about_and_licenses),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, fontWeight = FontWeight.W600),
                    color = onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.about_version_license, version),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.about_offline_statement),
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = onSurface.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }

            AlertRule()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(scrollState),
            ) {
                Text(
                    text = stringResource(R.string.about_credits_heading),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = onSurface.copy(alpha = 0.6f),
                )
                OPEN_SOURCE_CREDITS.forEachIndexed { index, entry ->
                    if (index > 0) AlertRule()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.W600,
                                lineHeight = 18.sp,
                            ),
                            color = onSurface,
                        )
                        Text(
                            text = entry.detail,
                            modifier = Modifier.padding(top = 2.dp),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                            ),
                            color = onSurface.copy(alpha = 0.65f),
                        )
                    }
                }
            }

            AlertRule()
            AlertAction(label = stringResource(R.string.done), emphasised = true, onClick = onDismiss)
        }
    }
}
