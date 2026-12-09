package dev.heyshaquib.melodrift.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.heyshaquib.melodrift.data.library.LocalMadeForYou
import dev.heyshaquib.melodrift.data.library.MadeForYouArtKind
import dev.heyshaquib.melodrift.data.model.CARD_ART_PX
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.ui.components.CoverPlaceholder
import dev.heyshaquib.melodrift.ui.components.thumbnailBorder
import kotlin.math.abs

private val STAR_RED = Color(0xFFFA2D48)
private val STAR_TILE_BG = Color(0xFFF2F2F7)
private val STAR_TILE_BORDER = Color.Black.copy(alpha = 0.08f)

/**
 * Apple-Music-matched artwork for the Favourite Songs playlist: clean light tile with a vivid
 * crimson five-point star centered inside.
 */
@Composable
fun FavouriteSongsArtwork(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    starFraction: Float = 0.56f,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(STAR_TILE_BG)
            .border(0.5.dp, STAR_TILE_BORDER, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = STAR_RED,
            modifier = Modifier.fillMaxSize(starFraction),
        )
    }
}

/**
 * Playlist cover artwork: renders [FavouriteSongsArtwork] for the built-in Favourites playlist, a
 * 2x2 track-art collage when four or more distinct covers are present, a single track cover, or a
 * clean music-list placeholder.
 */
@Composable
fun PlaylistCoverArtwork(
    coverUrls: List<String>,
    isLiked: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
) {
    if (isLiked) {
        FavouriteSongsArtwork(modifier = modifier, cornerRadius = cornerRadius)
        return
    }
    val shape = RoundedCornerShape(cornerRadius)
    val distinct = remember(coverUrls) { coverUrls.filter { it.isNotBlank() }.distinct().take(4) }
    Box(
        modifier = modifier
            .clip(shape)
            .thumbnailBorder(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        when {
            distinct.size >= 4 -> {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        CollageTile(distinct[0], Modifier.weight(1f).fillMaxHeight())
                        CollageTile(distinct[1], Modifier.weight(1f).fillMaxHeight())
                    }
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        CollageTile(distinct[2], Modifier.weight(1f).fillMaxHeight())
                        CollageTile(distinct[3], Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
            distinct.isNotEmpty() -> {
                CoverPlaceholder(Icons.AutoMirrored.Rounded.QueueMusic, Modifier.fillMaxSize())
                AsyncImage(
                    model = distinct.first().artworkAt(CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                CoverPlaceholder(Icons.AutoMirrored.Rounded.QueueMusic, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun CollageTile(url: String, modifier: Modifier) {
    AsyncImage(
        model = url.artworkAt(CARD_ART_PX / 2),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

/**
 * Circular artist portrait filling its circle edge-to-edge: custom artist picture or representative
 * album/track cover over a warm monogram fallback when the library lacks embedded artwork.
 */
@Composable
fun ArtistAvatar(
    artistName: String,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .thumbnailBorder(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        ArtistMonogramAvatar(
            artistName = artistName,
            modifier = Modifier
                .fillMaxSize()
                .then(if (!artworkUrl.isNullOrBlank()) Modifier.clearAndSetSemantics {} else Modifier),
        )
        if (!artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = artworkUrl.artworkAt(CARD_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun ArtistMonogramAvatar(artistName: String, modifier: Modifier = Modifier) {
    val colors = remember(artistName) { artistGradientColors(artistName) }
    val trimmed = artistName.trim()
    val isUnknown = trimmed.isEmpty() || trimmed.equals("Unknown Artist", ignoreCase = true)
    Box(
        modifier = modifier.background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center,
    ) {
        if (isUnknown) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxSize(0.52f),
            )
        } else {
            val initial = trimmed.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "A"
            Text(
                text = initial,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.92f),
                ),
                maxLines = 1,
            )
        }
    }
}

/**
 * Square artwork tile for Replay playlists and Made For You stations: renders Replay gradient badge
 * covers (`All Time`, `'26`, etc.) and collage/gradient station covers cleanly offline.
 */
@Composable
fun ReplayMixArtwork(
    kind: MadeForYouArtKind,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    compactBadge: Boolean = true,
) {
    val shape = RoundedCornerShape(cornerRadius)
    when (kind) {
        MadeForYouArtKind.ReplayAllTime -> ReplayGradientTile(
            headline = "All\nTime",
            colors = listOf(Color(0xFF00D2B8), Color(0xFF3E64FF), Color(0xFFFF3D6E), Color(0xFFFF9A2E)),
            modifier = modifier,
            shape = shape,
            compactBadge = compactBadge,
        )
        is MadeForYouArtKind.ReplayYear -> ReplayGradientTile(
            headline = LocalMadeForYou.replayShortYearLabel(kind.year),
            colors = replayYearGradient(kind.year),
            modifier = modifier,
            shape = shape,
            compactBadge = compactBadge,
        )
        is MadeForYouArtKind.Station -> StationMixTile(
            kind = kind,
            modifier = modifier,
            shape = shape,
            compactBadge = compactBadge,
        )
    }
}

@Composable
private fun ReplayGradientTile(
    headline: String,
    colors: List<Color>,
    modifier: Modifier,
    shape: RoundedCornerShape,
    compactBadge: Boolean,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .thumbnailBorder(shape)
            .background(Brush.linearGradient(colors))
            .padding(if (compactBadge) 6.dp else 18.dp),
    ) {
        Text(
            text = "Replay",
            fontSize = if (compactBadge) 8.sp else 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.align(Alignment.TopStart),
        )
        Text(
            text = headline,
            fontSize = if (compactBadge) 15.sp else 44.sp,
            lineHeight = if (compactBadge) 15.sp else 42.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Clip,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@Composable
private fun StationMixTile(
    kind: MadeForYouArtKind.Station,
    modifier: Modifier,
    shape: RoundedCornerShape,
    compactBadge: Boolean,
) {
    val colors = remember(kind.paletteIndex) {
        STATION_GRADIENTS[abs(kind.paletteIndex) % STATION_GRADIENTS.size]
    }
    Box(
        modifier = modifier
            .clip(shape)
            .thumbnailBorder(shape)
            .background(Brush.linearGradient(colors)),
    ) {
        val cover = kind.images.firstOrNull()
        if (cover != null) {
            AsyncImage(
                model = cover.artworkAt(CARD_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                colors.first().copy(alpha = 0.35f),
                                colors.last().copy(alpha = 0.78f),
                            ),
                        ),
                    ),
            )
        }
        Text(
            text = kind.badge,
            fontSize = if (compactBadge) 10.sp else 24.sp,
            lineHeight = if (compactBadge) 11.sp else 26.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(if (compactBadge) 6.dp else 18.dp),
        )
    }
}

private fun artistGradientColors(name: String): List<Color> {
    val index = abs(name.lowercase().hashCode()) % ARTIST_PALETTES.size
    return ARTIST_PALETTES[index]
}

private fun replayYearGradient(year: Int): List<Color> = when (abs(year) % 4) {
    0 -> listOf(Color(0xFF4CD964), Color(0xFF00C7BE), Color(0xFFFFB340))
    1 -> listOf(Color(0xFF64D2FF), Color(0xFF5E5CE6), Color(0xFFFF375F))
    2 -> listOf(Color(0xFFFF9F0A), Color(0xFFFF375F), Color(0xFFBF5AF2))
    else -> listOf(Color(0xFF30D158), Color(0xFF0A84FF), Color(0xFFBF5AF2))
}

private val ARTIST_PALETTES = listOf(
    listOf(Color(0xFF3A3F58), Color(0xFF5C6487)),
    listOf(Color(0xFF5B3A4E), Color(0xFF8C5A76)),
    listOf(Color(0xFF2D4C52), Color(0xFF477880)),
    listOf(Color(0xFF4C4332), Color(0xFF7A6B4F)),
    listOf(Color(0xFF3F3559), Color(0xFF65578D)),
    listOf(Color(0xFF523836), Color(0xFF845B58)),
)

private val STATION_GRADIENTS = listOf(
    listOf(Color(0xFF6E45E2), Color(0xFFFF2D55)),
    listOf(Color(0xFF0093E9), Color(0xFF80D0C7)),
    listOf(Color(0xFFFA709A), Color(0xFFFEE140)),
    listOf(Color(0xFF4FACFE), Color(0xFF00F2FE)),
    listOf(Color(0xFF43E97B), Color(0xFF38F9D7)),
    listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)),
)
