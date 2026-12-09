package dev.heyshaquib.melodrift.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.heyshaquib.melodrift.R
import java.io.File
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.ceil

/**
 * Circular listener avatar with a three-tier fallback matching Mornye + Melodrift:
 * in-memory preview or saved PNG file -> first uppercase grapheme -> Settings gear
 * (on top bars when unconfigured) or Person glyph.
 */
@Composable
fun ProfileAvatar(
    name: String = "",
    photoFile: File? = null,
    photoBitmap: ImageBitmap? = null,
    size: Dp = 40.dp,
    showSettingsGearFallback: Boolean = false,
    showBorder: Boolean = true,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val decodePx = remember(size, density.density) {
        ceil(with(density) { size.toPx() }).toInt().coerceAtLeast(1)
    }
    val initial = remember(name) { firstAvatarInitial(name) }

    var photoFailed by remember(photoFile?.path, photoFile?.lastModified()) {
        mutableStateOf(false)
    }
    val hasPhotoFile = photoFile != null && !photoFailed && photoFile.exists()

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            photoBitmap != null -> {
                Image(
                    bitmap = photoBitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (showBorder) Modifier.thumbnailBorder(CircleShape) else Modifier),
                )
            }
            hasPhotoFile -> {
                val request = remember(context, photoFile, decodePx) {
                    ImageRequest.Builder(context)
                        .data(photoFile)
                        .size(decodePx, decodePx)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    onError = { photoFailed = true },
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (showBorder) Modifier.thumbnailBorder(CircleShape) else Modifier),
                )
            }
            initial.isNotEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .then(if (showBorder) Modifier.thumbnailBorder(CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initial,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = (size.value * 0.42f).sp,
                        fontWeight = FontWeight.W600,
                        maxLines = 1,
                    )
                }
            }
            showSettingsGearFallback -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .thumbnailBorder(CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = contentDescription ?: stringResource(R.string.settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            else -> {
                AvatarPlaceholderBox(
                    size = size,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    contentDescription = contentDescription,
                )
            }
        }
    }
}

@Composable
private fun AvatarPlaceholderBox(
    size: Dp,
    containerColor: Color,
    contentColor: Color,
    contentDescription: String?,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(containerColor)
            .thumbnailBorder(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Person,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(size * 0.55f),
        )
    }
}

internal fun firstAvatarInitial(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return ""
    val iterator = BreakIterator.getCharacterInstance(Locale.getDefault())
    iterator.setText(trimmed)
    val start = iterator.first()
    val end = iterator.next()
    val first = if (start != BreakIterator.DONE && end != BreakIterator.DONE && end > start) {
        trimmed.substring(start, end)
    } else {
        trimmed.take(1)
    }
    return first.uppercase(Locale.getDefault())
}
