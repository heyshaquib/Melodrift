package dev.heyshaquib.melodrift.ui.profile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withTranslation
import androidx.palette.graphics.Palette
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.profile.LocalProfile
import dev.heyshaquib.melodrift.data.profile.ProfileQuality
import dev.heyshaquib.melodrift.data.profile.ProfileSnapshot
import dev.heyshaquib.melodrift.ui.components.firstAvatarInitial
import dev.heyshaquib.melodrift.ui.replay.Fonts
import dev.heyshaquib.melodrift.ui.replay.drawArtwork
import dev.heyshaquib.melodrift.ui.replay.drawLogo
import dev.heyshaquib.melodrift.ui.replay.ellipsised
import dev.heyshaquib.melodrift.ui.replay.loadBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt

enum class ProfileCardPart {
    IDENTITY,
    HIGHLIGHTS,
    TRAITS,
    TASTE,
    ARTISTS,
    TRACKS,
    SOUND,
}

enum class ProfileCardBackground {
    ARTWORK,
    COLOR,
    DARK,
    LIGHT,
}

enum class ProfileCardShape(val widthPx: Int, val heightPx: Int) {
    STORY(1080, 1920),
    SQUARE(1080, 1080),
}

data class ProfileCardStyle(
    val background: ProfileCardBackground = ProfileCardBackground.COLOR,
    val shape: ProfileCardShape = ProfileCardShape.STORY,
    val parts: Set<ProfileCardPart> = DEFAULT_PARTS,
) {
    fun toggled(part: ProfileCardPart): ProfileCardStyle {
        val next = parts.toMutableSet()
        if (!next.add(part)) next.remove(part)
        return copy(parts = next)
    }

    fun encode(): String {
        val partNames = ProfileCardPart.entries
            .filter { it in parts }
            .joinToString("|") { it.name }
        return "${background.name},${shape.name},$partNames"
    }

    companion object {
        val DEFAULT_PARTS = setOf(
            ProfileCardPart.IDENTITY,
            ProfileCardPart.HIGHLIGHTS,
            ProfileCardPart.TRAITS,
            ProfileCardPart.TASTE,
            ProfileCardPart.ARTISTS,
            ProfileCardPart.TRACKS,
        )

        fun decode(saved: String?): ProfileCardStyle {
            if (saved.isNullOrBlank()) return ProfileCardStyle()
            val fields = saved.split(',')
            val bg = fields.getOrNull(0)
                ?.let { name -> ProfileCardBackground.entries.firstOrNull { it.name == name } }
                ?: ProfileCardBackground.COLOR
            val sh = fields.getOrNull(1)
                ?.let { name -> ProfileCardShape.entries.firstOrNull { it.name == name } }
                ?: ProfileCardShape.STORY
            val parsedParts = fields.getOrNull(2)?.let { raw ->
                if (raw.isEmpty()) {
                    emptySet()
                } else {
                    raw.split('|').mapNotNullTo(LinkedHashSet()) { name ->
                        ProfileCardPart.entries.firstOrNull { it.name == name }
                    }
                }
            } ?: DEFAULT_PARTS
            return ProfileCardStyle(background = bg, shape = sh, parts = parsedParts)
        }
    }
}

private class PosterInk(
    val foreground: Int,
    val isDarkSurface: Boolean,
    val story: Boolean,
) {
    val secondary: Int = ColorUtils.setAlphaComponent(foreground, (255 * 0.72f).roundToInt())
    val stageFill: Int = ColorUtils.setAlphaComponent(
        foreground,
        (255 * if (isDarkSurface) 0.14f else 0.08f).roundToInt(),
    )
    val hairline: Int = ColorUtils.setAlphaComponent(
        foreground,
        (255 * if (isDarkSurface) 0.16f else 0.12f).roundToInt(),
    )
    val margin: Float = if (story) 66f else 56f
    val hairlinePad: Float = if (story) 24f else 18f
}

private data class MeasuredSection(
    val estimatedHeight: Float,
    val draw: (Canvas, Float, Float, Float) -> Float,
)

suspend fun renderProfilePoster(
    context: Context,
    profile: LocalProfile,
    snapshot: ProfileSnapshot,
    style: ProfileCardStyle,
    seedArtworkUrl: String?,
): Bitmap = coroutineScope {
    val overview = snapshot.overview
    val artists = overview.allTime.topArtists.take(5)
    val tracks = overview.allTime.topTracks.take(5)
    val needUrls = buildSet {
        if (!seedArtworkUrl.isNullOrBlank()) add(seedArtworkUrl)
        artists.forEach { it.artworkUrl?.let(::add) }
        tracks.forEach { it.artworkUrl?.let(::add) }
    }
    val covers = needUrls
        .associateWith { url -> async(Dispatchers.IO) { loadBitmap(context, url) } }
        .mapValues { it.value.await() }
    val avatarBitmap = async(Dispatchers.IO) {
        profile.photoFile?.takeIf { it.isFile }?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        }
    }.await()

    withContext(Dispatchers.Default) {
        val w = style.shape.widthPx
        val h = style.shape.heightPx
        val bitmap = createBitmap(w, h)
        val canvas = Canvas(bitmap)
        val fonts = Fonts(context)
        val light = style.background == ProfileCardBackground.LIGHT
        val story = style.shape == ProfileCardShape.STORY
        val ink = PosterInk(
            foreground = if (light) 0xFF111111.toInt() else Color.WHITE,
            isDarkSurface = !light,
            story = story,
        )

        val leadCover = seedArtworkUrl?.let { covers[it] }
            ?: artists.firstOrNull()?.artworkUrl?.let { covers[it] }
            ?: tracks.firstOrNull()?.artworkUrl?.let { covers[it] }

        drawProfilePosterBackdrop(
            canvas = canvas,
            width = w.toFloat(),
            height = h.toFloat(),
            background = style.background,
            cover = leadCover,
            accentFallback = 0xFFE63946.toInt(),
        )

        val contentW = w - ink.margin * 2f
        val footerTop = h - ink.margin - 44f

        val topBottom = drawIdentitySection(
            canvas = canvas,
            context = context,
            fonts = fonts,
            ink = ink,
            profile = profile,
            avatarBitmap = avatarBitmap,
            snapshot = snapshot,
            style = style,
            x = ink.margin,
            y = ink.margin,
            width = contentW,
        )

        // Render sections into a tall working measure or scale if combined sections exceed height.
        val rowsCount = if (!story || (ProfileCardPart.ARTISTS in style.parts && ProfileCardPart.TRACKS in style.parts)) 3 else 5
        val sections = buildBodySections(
            context = context,
            fonts = fonts,
            ink = ink,
            snapshot = snapshot,
            style = style,
            covers = covers,
            rowsCount = rowsCount,
        )

        val hasHighlights = ProfileCardPart.HIGHLIGHTS in style.parts
        val highlightsEst = if (hasHighlights && !story) 150f else 0f
        val contentHeightEst = if (!story && sections.size >= 3) {
            highlightsEst + (sections.sumOf { it.estimatedHeight.toDouble() }.toFloat() / 2f) + 80f
        } else {
            highlightsEst + sections.sumOf { it.estimatedHeight.toDouble() }.toFloat() + 40f
        }
        val availableH = (footerTop - 28f - topBottom).coerceAtLeast(180f)
        val fitScale = min(1f, availableH / contentHeightEst.coerceAtLeast(1f))

        canvas.withTranslation(ink.margin, topBottom) {
            scale(fitScale, fitScale)
        val virtualW = contentW / fitScale
        var curY = 0f

        if (!story && hasHighlights) {
            curY = drawHairline(canvas, 0f, curY + ink.hairlinePad * 0.5f, virtualW, ink.hairline)
            curY += ink.hairlinePad
            curY = drawHighlightsBand(canvas, context, fonts, ink, snapshot, 0f, curY, virtualW)
        }

        if (!story && sections.size >= 3) {
            val colGap = 40f
            val colW = (virtualW - colGap) / 2f
            val leftCol = mutableListOf<MeasuredSection>()
            val rightCol = mutableListOf<MeasuredSection>()
            var h0 = 0f
            var h1 = 0f
            sections.forEach { sec ->
                if (h0 <= h1) {
                    leftCol.add(sec)
                    h0 += sec.estimatedHeight
                } else {
                    rightCol.add(sec)
                    h1 += sec.estimatedHeight
                }
            }
            curY = drawHairline(canvas, 0f, curY + ink.hairlinePad * 0.6f, virtualW, ink.hairline)
            val colsStartY = curY + ink.hairlinePad
            var yLeft = colsStartY
            leftCol.forEachIndexed { idx, sec ->
                if (idx > 0) {
                    yLeft = drawHairline(canvas, 0f, yLeft + ink.hairlinePad * 0.5f, colW, ink.hairline)
                    yLeft += ink.hairlinePad * 0.6f
                }
                yLeft = sec.draw(canvas, 0f, yLeft, colW)
            }
            var yRight = colsStartY
            val rightX = colW + colGap
            rightCol.forEachIndexed { idx, sec ->
                if (idx > 0) {
                    yRight = drawHairline(canvas, rightX, yRight + ink.hairlinePad * 0.5f, colW, ink.hairline)
                    yRight += ink.hairlinePad * 0.6f
                }
                yRight = sec.draw(canvas, rightX, yRight, colW)
            }
            val dividerX = colW + colGap / 2f
            canvas.drawLine(
                dividerX,
                colsStartY,
                dividerX,
                maxOf(yLeft, yRight),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ink.hairline
                    strokeWidth = 2f
                },
            )
        } else {
            sections.forEach { sec ->
                curY = drawHairline(canvas, 0f, curY + ink.hairlinePad * 0.5f, virtualW, ink.hairline)
                curY += ink.hairlinePad * 0.6f
                curY = sec.draw(canvas, 0f, curY, virtualW)
            }
        }
        }

        drawPosterBrandFooter(canvas, context, fonts, ink, w.toFloat(), h.toFloat())
        avatarBitmap?.recycle()
        bitmap
    }
}

private fun buildBodySections(
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    snapshot: ProfileSnapshot,
    style: ProfileCardStyle,
    covers: Map<String, Bitmap?>,
    rowsCount: Int,
): List<MeasuredSection> {
    val overview = snapshot.overview
    val traits = snapshot.traits
    val parts = style.parts
    val artists = ProfileCardPart.ARTISTS in parts && overview.allTime.topArtists.isNotEmpty()
    val tracks = ProfileCardPart.TRACKS in parts && overview.allTime.topTracks.isNotEmpty()
    val bothLists = artists && tracks

    return buildList {
        if (ProfileCardPart.TRAITS in parts && traits.isNotEmpty()) {
            add(
                MeasuredSection(200f) { canvas, x, y, w ->
                    drawTraitsBand(canvas, context, fonts, ink, traits, x, y, w)
                },
            )
        }
        if (ink.story && ProfileCardPart.HIGHLIGHTS in parts) {
            add(
                MeasuredSection(150f) { canvas, x, y, w ->
                    drawHighlightsBand(canvas, context, fonts, ink, snapshot, x, y, w)
                },
            )
        }
        if (ProfileCardPart.TASTE in parts && overview.genres.isNotEmpty() && overview.genreMs > 0L) {
            add(
                MeasuredSection(165f) { canvas, x, y, w ->
                    drawTasteBand(canvas, context, fonts, ink, snapshot, x, y, w)
                },
            )
        }
        if (bothLists && ink.story) {
            add(
                MeasuredSection(110f + rowsCount * 96f) { canvas, x, y, w ->
                    val gap = 36f
                    val halfW = (w - gap) / 2f
                    val y1 = drawArtistsBand(canvas, context, fonts, ink, snapshot, covers, rowsCount, compact = true, x = x, y = y, width = halfW)
                    val y2 = drawTracksBand(canvas, context, fonts, ink, snapshot, covers, rowsCount, compact = true, x = x + halfW + gap, y = y, width = halfW)
                    canvas.drawLine(
                        x + halfW + gap / 2f,
                        y,
                        x + halfW + gap / 2f,
                        maxOf(y1, y2),
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = ink.hairline
                            strokeWidth = 2f
                        },
                    )
                    maxOf(y1, y2)
                },
            )
        } else {
            if (artists) {
                add(
                    MeasuredSection(100f + rowsCount * 98f) { canvas, x, y, w ->
                        drawArtistsBand(canvas, context, fonts, ink, snapshot, covers, rowsCount, compact = false, x = x, y = y, width = w)
                    },
                )
            }
            if (tracks) {
                add(
                    MeasuredSection(100f + rowsCount * 98f) { canvas, x, y, w ->
                        drawTracksBand(canvas, context, fonts, ink, snapshot, covers, rowsCount, compact = false, x = x, y = y, width = w)
                    },
                )
            }
        }
        if (ProfileCardPart.SOUND in parts && overview.sound.qualityMs > 0L) {
            add(
                MeasuredSection(165f) { canvas, x, y, w ->
                    drawSoundBand(canvas, context, fonts, ink, snapshot, x, y, w)
                },
            )
        }
    }
}

private fun drawIdentitySection(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    profile: LocalProfile,
    avatarBitmap: Bitmap?,
    snapshot: ProfileSnapshot,
    style: ProfileCardStyle,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val stage = if (ink.story) 184f else 144f
    val radius = stage * 0.28f
    val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink.stageFill }
    canvas.drawRoundRect(RectF(x, y, x + stage, y + stage), radius, radius, badgePaint)

    val inner = stage * 0.70f
    val innerX = x + (stage - inner) / 2f
    val innerY = y + (stage - inner) / 2f
    val showIdentity = ProfileCardPart.IDENTITY in style.parts

    if (showIdentity) {
        if (avatarBitmap != null) {
            drawArtwork(canvas, avatarBitmap, "", innerX, innerY, inner, circular = true)
        } else {
            val initial = firstAvatarInitial(profile.name)
            val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(ink.foreground, if (ink.isDarkSurface) 46 else 26)
            }
            canvas.drawCircle(innerX + inner / 2f, innerY + inner / 2f, inner / 2f, circlePaint)
            if (initial.isNotEmpty()) {
                val initPaint = fonts.heading(inner * 0.44f, ink.foreground).apply {
                    textAlign = Paint.Align.CENTER
                }
                val metrics = initPaint.fontMetrics
                val baseline = innerY + inner / 2f - (metrics.ascent + metrics.descent) / 2f
                canvas.drawText(initial, innerX + inner / 2f, baseline, initPaint)
            } else {
                drawCenterLogoMark(canvas, context, innerX, innerY, inner, ink.foreground)
            }
        }
    } else {
        drawCenterLogoMark(canvas, context, innerX, innerY, inner * 0.85f, ink.foreground, centerBox = inner)
    }

    val textX = x + stage + 34f
    val textW = (x + width - textX).coerceAtLeast(100f)
    val headlineText = if (showIdentity && profile.name.isNotBlank()) {
        profile.name.trim()
    } else {
        context.getString(R.string.profile_share_headline)
    }
    val headlinePaint = fonts.heading(if (ink.story) 54f else 44f, ink.foreground)
    val headlineY = y + stage * 0.48f
    canvas.drawText(ellipsised(headlineText, headlinePaint, textW), textX, headlineY, headlinePaint)

    val since = snapshot.overview.since
    if (since != null) {
        val locale = currentLocale(context)
        val monthYear = since.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
        val sinceStr = context.getString(R.string.profile_listening_since, monthYear)
        val sincePaint = fonts.body(28f, ink.secondary)
        canvas.drawText(ellipsised(sinceStr, sincePaint, textW), textX, headlineY + 42f, sincePaint)
    }
    return y + stage + 14f
}

private fun drawCenterLogoMark(
    canvas: Canvas,
    context: Context,
    left: Float,
    top: Float,
    size: Float,
    tint: Int,
    centerBox: Float = size,
) {
    val logo = runCatching {
        ResourcesCompat.getDrawable(context.resources, R.drawable.ic_logo, null)
    }.getOrNull() ?: return
    val pad = (centerBox - size) / 2f
    logo.mutate()
    logo.setTint(tint)
    logo.setBounds(
        (left + pad).roundToInt(),
        (top + pad).roundToInt(),
        (left + pad + size).roundToInt(),
        (top + pad + size).roundToInt(),
    )
    logo.draw(canvas)
}

private fun drawHighlightsBand(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    snapshot: ProfileSnapshot,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val all = snapshot.overview.allTime
    val heroText = profileDuration(context, all.totalMs)
    val heroPaint = fonts.heading(if (ink.story) 92f else 72f, ink.foreground)
    val labelPaint = fonts.body(24f, ink.secondary)

    val col1W = width * 0.50f
    val col2W = width * 0.24f
    val col2X = x + col1W + 14f
    val col3X = col2X + col2W + 14f
    val valSmallPaint = fonts.heading(if (ink.story) 46f else 38f, ink.foreground)

    val baseline = y + (if (ink.story) 78f else 62f)
    canvas.drawText(ellipsised(heroText, heroPaint, col1W), x, baseline, heroPaint)
    canvas.drawText(ellipsised(profileCount(context, all.distinctSongs), valSmallPaint, col2W), col2X, baseline, valSmallPaint)
    canvas.drawText(ellipsised(profileCount(context, all.distinctArtists), valSmallPaint, width - (col3X - x)), col3X, baseline, valSmallPaint)

    val labelY = baseline + 34f
    canvas.drawText(context.getString(R.string.profile_stat_listening), x, labelY, labelPaint)
    canvas.drawText(context.getString(R.string.profile_stat_songs), col2X, labelY, labelPaint)
    canvas.drawText(context.getString(R.string.profile_stat_artists), col3X, labelY, labelPaint)

    return labelY + 14f
}

private fun drawTraitsBand(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    traits: List<dev.heyshaquib.melodrift.data.profile.ProfileTraitFact>,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val lead = traits.first()
    val headerPaint = fonts.label(24f, ink.secondary)
    canvas.drawText(context.getString(R.string.profile_traits).uppercase(), x, y + 22f, headerPaint)
    val titlePaint = fonts.heading(if (ink.story) 48f else 40f, ink.foreground)
    val leadY = y + (if (ink.story) 78f else 68f)
    canvas.drawText(ellipsised(profileTraitName(context, lead), titlePaint, width), x, leadY, titlePaint)

    val bodyPaint = fonts.body(26f, ink.secondary)
    val bodyY = leadY + 38f
    canvas.drawText(ellipsised(profileTraitBody(context, lead), bodyPaint, width), x, bodyY, bodyPaint)
    var curY = bodyY + 10f
    if (traits.size > 1) {
        val more = traits.drop(1).take(3).joinToString(" · ") { profileTraitName(context, it) }
        val morePaint = fonts.body(26f, ink.foreground, bold = true)
        curY += 34f
        canvas.drawText(ellipsised(more, morePaint, width), x, curY, morePaint)
    }
    return curY + 8f
}

private fun drawTasteBand(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    snapshot: ProfileSnapshot,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val genres = snapshot.overview.genres.take(5)
    val total = snapshot.overview.genreMs.coerceAtLeast(1L)
    val other = (total - genres.sumOf { it.ms }).coerceAtLeast(0L)
    val parts = buildList {
        genres.forEachIndexed { idx, genre ->
            val argb = profileChartColorArgb(ink.isDarkSurface, idx) ?: ink.secondary
            add(Triple(genre.name, genre.ms, argb))
        }
        if (other > 0L) {
            add(Triple(context.getString(R.string.profile_taste_other), other, ink.secondary))
        }
    }
    return drawPosterPartsBand(
        canvas = canvas,
        context = context,
        fonts = fonts,
        ink = ink,
        title = context.getString(R.string.profile_taste),
        trailing = null,
        parts = parts,
        total = total,
        x = x,
        y = y,
        width = width,
    )
}

private fun drawSoundBand(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    snapshot: ProfileSnapshot,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val sound = snapshot.overview.sound
    val total = sound.qualityMs.coerceAtLeast(1L)
    val parts = ProfileQuality.entries.mapNotNull { tier ->
        val ms = sound.quality[tier] ?: 0L
        if (ms > 0L) {
            Triple(
                profileQualityName(context, tier),
                ms,
                profileQualityColorArgb(ink.isDarkSurface, tier, ink.secondary),
            )
        } else {
            null
        }
    }
    return drawPosterPartsBand(
        canvas = canvas,
        context = context,
        fonts = fonts,
        ink = ink,
        title = context.getString(R.string.profile_sound),
        trailing = sound.formats.firstOrNull()?.name,
        parts = parts,
        total = total,
        x = x,
        y = y,
        width = width,
    )
}

private fun drawPosterPartsBand(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    title: String,
    trailing: String?,
    parts: List<Triple<String, Long, Int>>,
    total: Long,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val titlePaint = fonts.body(30f, ink.foreground, bold = true)
    canvas.drawText(title, x, y + 26f, titlePaint)
    if (!trailing.isNullOrBlank()) {
        val trailPaint = fonts.body(24f, ink.secondary).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText(trailing, x + width, y + 26f, trailPaint)
    }

    val barTop = y + 44f
    val barH = if (ink.story) 26f else 22f
    val gap = 4f
    val usableW = (width - gap * (parts.size - 1).coerceAtLeast(0)).coerceAtLeast(10f)
    var barX = x
    parts.forEachIndexed { idx, (_, ms, color) ->
        val partW = if (idx == parts.lastIndex) {
            (x + width - barX).coerceAtLeast(8f)
        } else {
            ((ms.toDouble() / total.toDouble()) * usableW).toFloat().coerceAtLeast(8f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        canvas.drawRoundRect(RectF(barX, barTop, barX + partW, barTop + barH), 8f, 8f, paint)
        barX += partW + gap
    }

    var legendX = x
    var legendY = barTop + barH + 34f
    val dotR = 8f
    val namePaint = fonts.body(24f, ink.secondary)
    val pctPaint = fonts.body(24f, ink.foreground, bold = true)
    parts.forEach { (label, ms, color) ->
        val pctStr = " ${profilePercent(context, ms.toDouble() / total.toDouble())}"
        val itemW = dotR * 2f + 10f + namePaint.measureText(label) + pctPaint.measureText(pctStr) + 22f
        if (legendX + itemW > x + width && legendX > x) {
            legendX = x
            legendY += 32f
        }
        canvas.drawCircle(legendX + dotR, legendY - 8f, dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        val tx = legendX + dotR * 2f + 10f
        canvas.drawText(label, tx, legendY, namePaint)
        canvas.drawText(pctStr, tx + namePaint.measureText(label), legendY, pctPaint)
        legendX += itemW
    }
    return legendY + 10f
}

private fun drawArtistsBand(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    snapshot: ProfileSnapshot,
    covers: Map<String, Bitmap?>,
    rows: Int,
    compact: Boolean,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val titlePaint = fonts.body(30f, ink.foreground, bold = true)
    canvas.drawText(context.getString(R.string.top_artists), x, y + 26f, titlePaint)
    var curY = y + 48f
    val rowH = if (compact) 82f else 92f
    val artSize = if (compact) 62f else 72f
    val artists = snapshot.overview.allTime.topArtists.take(rows)
    artists.forEachIndexed { idx, artist ->
        val rankPaint = fonts.heading(26f, if (idx == 0) ink.foreground else ink.secondary)
        canvas.drawText("${idx + 1}", x, curY + artSize * 0.62f, rankPaint)
        val artX = x + (if (compact) 34f else 42f)
        drawArtwork(canvas, artist.artworkUrl?.let { covers[it] }, artist.name, artX, curY, artSize, circular = true)
        val textX = artX + artSize + 18f
        val textW = (x + width - textX).coerceAtLeast(40f)
        val namePaint = fonts.body(if (compact) 25f else 28f, ink.foreground, bold = true)
        val subPaint = fonts.body(22f, ink.secondary)
        canvas.drawText(ellipsised(artist.name, namePaint, textW), textX, curY + 30f, namePaint)
        canvas.drawText(ellipsised(profileDuration(context, artist.ms), subPaint, textW), textX, curY + 60f, subPaint)
        curY += rowH
    }
    return curY
}

private fun drawTracksBand(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    snapshot: ProfileSnapshot,
    covers: Map<String, Bitmap?>,
    rows: Int,
    compact: Boolean,
    x: Float,
    y: Float,
    width: Float,
): Float {
    val titlePaint = fonts.body(30f, ink.foreground, bold = true)
    canvas.drawText(context.getString(R.string.top_songs), x, y + 26f, titlePaint)
    var curY = y + 48f
    val rowH = if (compact) 82f else 92f
    val artSize = if (compact) 62f else 72f
    val tracks = snapshot.overview.allTime.topTracks.take(rows)
    tracks.forEachIndexed { idx, track ->
        val rankPaint = fonts.heading(26f, if (idx == 0) ink.foreground else ink.secondary)
        canvas.drawText("${idx + 1}", x, curY + artSize * 0.62f, rankPaint)
        val artX = x + (if (compact) 34f else 42f)
        drawArtwork(canvas, track.artworkUrl?.let { covers[it] }, track.title, artX, curY, artSize, circular = false)
        val textX = artX + artSize + 18f
        val textW = (x + width - textX).coerceAtLeast(40f)
        val namePaint = fonts.body(if (compact) 25f else 28f, ink.foreground, bold = true)
        val subPaint = fonts.body(22f, ink.secondary)
        val artistText = track.artist.trim().ifEmpty { context.getString(R.string.unknown_artist) }
        canvas.drawText(ellipsised(track.title, namePaint, textW), textX, curY + 30f, namePaint)
        canvas.drawText(ellipsised(artistText, subPaint, textW), textX, curY + 60f, subPaint)
        curY += rowH
    }
    return curY
}

private fun drawHairline(canvas: Canvas, x: Float, y: Float, width: Float, color: Int): Float {
    canvas.drawLine(
        x,
        y,
        x + width,
        y,
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 2f
        },
    )
    return y + 2f
}

private fun drawPosterBrandFooter(
    canvas: Canvas,
    context: Context,
    fonts: Fonts,
    ink: PosterInk,
    width: Float,
    height: Float,
) {
    val baseline = height - ink.margin
    drawLogo(canvas, context, width - ink.margin, baseline)
    val footerPaint = fonts.label(22f, ink.secondary, tracking = 0.08f)
    canvas.drawText(context.getString(R.string.melodrift), ink.margin, baseline, footerPaint)
}

private fun drawProfilePosterBackdrop(
    canvas: Canvas,
    width: Float,
    height: Float,
    background: ProfileCardBackground,
    cover: Bitmap?,
    accentFallback: Int,
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    when (background) {
        ProfileCardBackground.LIGHT -> {
            paint.shader = LinearGradient(
                0f,
                0f,
                0f,
                height,
                0xFFFFFFFF.toInt(),
                0xFFEDE9E1.toInt(),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, width, height, paint)
        }
        ProfileCardBackground.DARK -> {
            paint.shader = LinearGradient(
                0f,
                0f,
                0f,
                height,
                0xFF26262B.toInt(),
                0xFF0B0B0D.toInt(),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, width, height, paint)
        }
        ProfileCardBackground.COLOR -> {
            val baseColor = extractDominantColor(cover, accentFallback)
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(baseColor, hsl)
            hsl[1] = hsl[1].coerceIn(0.25f, 0.60f)
            hsl[2] = 0.44f
            val topLeft = ColorUtils.HSLToColor(hsl)
            hsl[2] = 0.20f
            val bottomRight = ColorUtils.HSLToColor(hsl)
            paint.shader = LinearGradient(0f, 0f, width, height, topLeft, bottomRight, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, width, height, paint)
        }
        ProfileCardBackground.ARTWORK -> {
            canvas.drawColor(0xFF1B1B1F.toInt())
            if (cover != null) {
                val blurred = createBlurredPosterBackdrop(cover)
                val scale = maxOf(width / blurred.width, height / blurred.height) * 1.15f
                val w = blurred.width * scale
                val h = blurred.height * scale
                val dst = RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
                canvas.drawBitmap(blurred, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                blurred.recycle()
            }
            canvas.drawColor(0x47000000)
        }
    }
}

private fun extractDominantColor(cover: Bitmap?, fallback: Int): Int {
    if (cover == null) return fallback
    val palette = Palette.from(cover).generate()
    return palette.getVibrantColor(
        palette.getMutedColor(
            palette.getDominantColor(fallback),
        ),
    )
}

/** Fast 3-pass separable box blur on a 180px working bitmap for smooth frosted artwork cards. */
private fun createBlurredPosterBackdrop(source: Bitmap): Bitmap {
    val targetW = 180
    val targetH = ((source.height.toFloat() / source.width.coerceAtLeast(1)) * targetW)
        .roundToInt()
        .coerceIn(64, 320)
    val working = source.scale(targetW, targetH)
        .copy(Bitmap.Config.ARGB_8888, true)
    val pixels = IntArray(targetW * targetH)
    val scratch = IntArray(targetW * targetH)
    working.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
    val radius = 14
    repeat(3) {
        boxPass(pixels, scratch, lines = targetH, lineStride = targetW, span = targetW, step = 1, radius = radius)
        boxPass(scratch, pixels, lines = targetW, lineStride = 1, span = targetH, step = targetW, radius = radius)
    }
    working.setPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
    return working
}

private fun boxPass(
    src: IntArray,
    dst: IntArray,
    lines: Int,
    lineStride: Int,
    span: Int,
    step: Int,
    radius: Int,
) {
    val window = radius * 2 + 1
    for (line in 0 until lines) {
        val base = line * lineStride
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val c = src[base + i.coerceIn(0, span - 1) * step]
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
        }
        for (i in 0 until span) {
            dst[base + i * step] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
            val near = src[base + (i - radius).coerceIn(0, span - 1) * step]
            val far = src[base + (i + radius + 1).coerceIn(0, span - 1) * step]
            r += ((far shr 16) and 0xFF) - ((near shr 16) and 0xFF)
            g += ((far shr 8) and 0xFF) - ((near shr 8) and 0xFF)
            b += (far and 0xFF) - (near and 0xFF)
        }
    }
}
