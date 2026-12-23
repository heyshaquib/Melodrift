package dev.heyshaquib.melodrift.ui.profile

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.profile.LocalProfile
import dev.heyshaquib.melodrift.data.profile.ProfileSnapshot
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.ui.replay.ShareAction
import dev.heyshaquib.melodrift.ui.replay.cacheForSharing
import dev.heyshaquib.melodrift.ui.replay.saveToGallery
import dev.heyshaquib.melodrift.ui.replay.sendIntent
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileShareScreen(
    profile: LocalProfile,
    snapshot: ProfileSnapshot,
    currentSongArtworkUrl: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val savedStyleRaw by AppSettings.profileCardStyle.collectAsStateWithLifecycle()

    var style by remember { mutableStateOf(ProfileCardStyle.decode(savedStyleRaw)) }
    var poster by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }

    val seedArtwork = remember(snapshot, currentSongArtworkUrl) {
        currentSongArtworkUrl
            ?: snapshot.overview.allTime.topTracks.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
            ?: snapshot.overview.allTime.topArtists.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
            ?: snapshot.overview.allTime.topAlbums.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
    }

    val offeredParts = remember(snapshot) {
        val ov = snapshot.overview
        buildList {
            add(ProfileCardPart.IDENTITY)
            add(ProfileCardPart.HIGHLIGHTS)
            if (snapshot.traits.isNotEmpty()) add(ProfileCardPart.TRAITS)
            if (ov.genres.isNotEmpty() && ov.genreMs > 0L) add(ProfileCardPart.TASTE)
            if (ov.allTime.topArtists.isNotEmpty()) add(ProfileCardPart.ARTISTS)
            if (ov.allTime.topTracks.isNotEmpty()) add(ProfileCardPart.TRACKS)
            if (ov.sound.qualityMs > 0L) add(ProfileCardPart.SOUND)
        }
    }

    fun updateStyle(next: ProfileCardStyle) {
        style = next
        AppSettings.setProfileCardStyle(next.encode())
    }

    LaunchedEffect(profile, snapshot, style, seedArtwork) {
        poster = null
        failed = false
        saved = false
        poster = runCatching {
            renderProfilePoster(
                context = context,
                profile = profile,
                snapshot = snapshot,
                style = style,
                seedArtworkUrl = seedArtwork,
            )
        }.onFailure {
            failed = true
        }.getOrNull()
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.profile_share),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.55f)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val aspect = style.shape.widthPx.toFloat() / style.shape.heightPx.toFloat()
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(aspect, matchHeightConstraintsFirst = true)
                        .shadow(16.dp, RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = poster
                    when {
                        bmp != null -> Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = stringResource(R.string.profile_share),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        failed -> Text(
                            text = stringResource(R.string.couldnt_draw_picture),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp),
                        )
                        else -> CircularProgressIndicator()
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.45f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControlSectionLabel(stringResource(R.string.profile_share_show))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        offeredParts.forEach { part ->
                            val (label, icon) = partLabelAndIcon(part)
                            val selected = part in style.parts
                            FilterChip(
                                selected = selected,
                                onClick = { updateStyle(style.toggled(part)) },
                                label = { Text(label) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControlSectionLabel(stringResource(R.string.profile_share_background))
                    BackgroundSwatchRow(
                        selected = style.background,
                        onSelect = { updateStyle(style.copy(background = it)) },
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ControlSectionLabel(stringResource(R.string.profile_share_shape))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val shapes = ProfileCardShape.entries
                        shapes.forEachIndexed { index, shape ->
                            val label = if (shape == ProfileCardShape.STORY) {
                                stringResource(R.string.profile_share_shape_story)
                            } else {
                                stringResource(R.string.profile_share_shape_square)
                            }
                            val icon = if (shape == ProfileCardShape.STORY) {
                                Icons.Rounded.CropPortrait
                            } else {
                                Icons.Rounded.CropSquare
                            }
                            SegmentedButton(
                                selected = style.shape == shape,
                                onClick = { updateStyle(style.copy(shape = shape)) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = shapes.size),
                                icon = {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val ready = poster != null
                ShareAction(
                    label = stringResource(R.string.save),
                    savedLabel = stringResource(R.string.saved),
                    icon = Icons.Rounded.Download,
                    accent = false,
                    enabled = ready && !saved,
                    saved = saved,
                    modifier = Modifier.weight(1f),
                ) {
                    val image = poster ?: return@ShareAction
                    scope.launch {
                        saved = saveToGallery(
                            context = context,
                            bitmap = image,
                            label = style.shape.name.lowercase(),
                            prefix = "melodrift-profile",
                        )
                    }
                }
                ShareAction(
                    label = stringResource(R.string.share),
                    icon = Icons.Rounded.IosShare,
                    accent = true,
                    enabled = ready,
                    modifier = Modifier.weight(1f),
                ) {
                    val image = poster ?: return@ShareAction
                    scope.launch {
                        val uri = cacheForSharing(context, image, fileName = "profile.png")
                            ?: return@launch
                        context.startActivity(
                            Intent.createChooser(
                                sendIntent(uri),
                                resources.getString(R.string.profile_share),
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun BackgroundSwatchRow(
    selected: ProfileCardBackground,
    onSelect: (ProfileCardBackground) -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ProfileCardBackground.entries.forEach { bg ->
            val label = when (bg) {
                ProfileCardBackground.ARTWORK -> stringResource(R.string.profile_share_bg_artwork)
                ProfileCardBackground.COLOR -> stringResource(R.string.profile_share_bg_color)
                ProfileCardBackground.DARK -> stringResource(R.string.profile_share_bg_dark)
                ProfileCardBackground.LIGHT -> stringResource(R.string.profile_share_bg_light)
            }
            val brush = when (bg) {
                ProfileCardBackground.ARTWORK -> Brush.linearGradient(
                    listOf(Color(0xFF8E6BBF), Color(0xFF2C5E8C)),
                )
                ProfileCardBackground.COLOR -> Brush.linearGradient(
                    listOf(primary, primaryContainer),
                )
                ProfileCardBackground.DARK -> Brush.verticalGradient(
                    listOf(Color(0xFF2A2A2A), Color(0xFF0E0E0E)),
                )
                ProfileCardBackground.LIGHT -> Brush.verticalGradient(
                    listOf(Color(0xFFFFFFFF), Color(0xFFE8E4DC)),
                )
            }
            val active = bg == selected
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(bg) }
                    .padding(3.dp)
                    .semantics { contentDescription = label },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(brush),
                )
            }
        }
    }
}

@Composable
private fun partLabelAndIcon(part: ProfileCardPart): Pair<String, ImageVector> = when (part) {
    ProfileCardPart.IDENTITY -> stringResource(R.string.profile_share_part_identity) to Icons.Rounded.PersonOutline
    ProfileCardPart.HIGHLIGHTS -> stringResource(R.string.profile_all_time) to Icons.Rounded.Leaderboard
    ProfileCardPart.TRAITS -> stringResource(R.string.profile_traits) to Icons.Rounded.AutoAwesome
    ProfileCardPart.TASTE -> stringResource(R.string.profile_taste) to Icons.Rounded.DonutLarge
    ProfileCardPart.ARTISTS -> stringResource(R.string.top_artists) to Icons.Rounded.MicNone
    ProfileCardPart.TRACKS -> stringResource(R.string.top_songs) to Icons.Rounded.MusicNote
    ProfileCardPart.SOUND -> stringResource(R.string.profile_sound) to Icons.Rounded.GraphicEq
}
