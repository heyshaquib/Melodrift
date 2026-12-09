package dev.heyshaquib.melodrift.ui.profile

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material.icons.rounded.Weekend
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.profile.ProfileDaypart
import dev.heyshaquib.melodrift.data.profile.ProfileOverview
import dev.heyshaquib.melodrift.data.profile.ProfileQuality
import dev.heyshaquib.melodrift.data.profile.ProfileSnapshot
import dev.heyshaquib.melodrift.data.profile.ProfileTrait
import dev.heyshaquib.melodrift.data.profile.ProfileTraitFact
import java.text.NumberFormat
import java.util.Locale

private val LIGHT_CHART_COLORS = intArrayOf(
    0xFF2A78D6.toInt(),
    0xFFEB6834.toInt(),
    0xFF1BAF7A.toInt(),
    0xFFEDA100.toInt(),
    0xFFE87BA4.toInt(),
    0xFF008300.toInt(),
    0xFF6250D6.toInt(),
    0xFFE34948.toInt(),
)

private val DARK_CHART_COLORS = intArrayOf(
    0xFF3987E5.toInt(),
    0xFFD95926.toInt(),
    0xFF199E70.toInt(),
    0xFFC98500.toInt(),
    0xFFD55181.toInt(),
    0xFF0CA30C.toInt(),
    0xFF9085E9.toInt(),
    0xFFE66767.toInt(),
)

internal fun profileChartColorArgb(dark: Boolean, slot: Int): Int? {
    if (slot !in 0..7) return null
    return if (dark) DARK_CHART_COLORS[slot] else LIGHT_CHART_COLORS[slot]
}

internal fun profileChartColor(dark: Boolean, slot: Int, fallback: Color): Color =
    profileChartColorArgb(dark, slot)?.let(::Color) ?: fallback

internal fun profileQualityColorArgb(dark: Boolean, tier: ProfileQuality, lossyArgb: Int): Int = when (tier) {
    ProfileQuality.HI_RES -> profileChartColorArgb(dark, 3) ?: lossyArgb
    ProfileQuality.LOSSLESS -> profileChartColorArgb(dark, 0) ?: lossyArgb
    ProfileQuality.LOSSY -> lossyArgb
}

internal fun profileQualityColor(dark: Boolean, tier: ProfileQuality, lossy: Color): Color = when (tier) {
    ProfileQuality.HI_RES -> profileChartColor(dark, 3, lossy)
    ProfileQuality.LOSSLESS -> profileChartColor(dark, 0, lossy)
    ProfileQuality.LOSSY -> lossy
}

internal fun currentLocale(context: Context): Locale =
    context.resources.configuration.locales[0] ?: Locale.getDefault()

internal fun profileDuration(context: Context, ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    val minutes = (safeMs / 60_000L).toInt()
    if (minutes < 60) {
        return context.getString(R.string.minutes_short, minutes)
    }
    val hours = safeMs.toDouble() / 3_600_000.0
    val nf = NumberFormat.getNumberInstance(currentLocale(context)).apply {
        val decimals = if (hours < 10.0) 1 else 0
        minimumFractionDigits = decimals
        maximumFractionDigits = decimals
    }
    return context.getString(R.string.profile_hours, nf.format(hours))
}

internal fun profileCount(context: Context, value: Int): String =
    NumberFormat.getIntegerInstance(currentLocale(context)).format(value)

internal fun profilePercent(context: Context, share: Double): String =
    NumberFormat.getPercentInstance(currentLocale(context)).apply {
        maximumFractionDigits = 0
    }.format(share.coerceIn(0.0, 10.0))

internal fun formatClockDuration(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

internal fun profileTraitIcon(trait: ProfileTrait): ImageVector = when (trait) {
    ProfileTrait.ON_A_STREAK -> Icons.Rounded.LocalFireDepartment
    ProfileTrait.DAILY_RITUAL -> Icons.Rounded.EventRepeat
    ProfileTrait.MARATHON -> Icons.AutoMirrored.Rounded.DirectionsRun
    ProfileTrait.ON_THE_RISE -> Icons.AutoMirrored.Rounded.TrendingUp
    ProfileTrait.AUDIOPHILE -> Icons.Rounded.GraphicEq
    ProfileTrait.LOSSLESS_PURIST -> Icons.Rounded.Diamond
    ProfileTrait.NIGHT_OWL -> Icons.Rounded.Bedtime
    ProfileTrait.EARLY_BIRD -> Icons.Rounded.WbTwilight
    ProfileTrait.DAYTIME -> Icons.Rounded.WbSunny
    ProfileTrait.SUNSET -> Icons.Rounded.NightsStay
    ProfileTrait.WEEKENDER -> Icons.Rounded.Weekend
    ProfileTrait.WORKDAY -> Icons.Rounded.WorkOutline
    ProfileTrait.LOYAL -> Icons.Rounded.FavoriteBorder
    ProfileTrait.DEVOTEE -> Icons.Rounded.Album
    ProfileTrait.EXPLORER -> Icons.Rounded.Explore
    ProfileTrait.SONG_HUNTER -> Icons.AutoMirrored.Rounded.ManageSearch
    ProfileTrait.ECLECTIC -> Icons.Rounded.AutoAwesome
    ProfileTrait.THROWBACK -> Icons.Rounded.Radio
    ProfileTrait.FRESH_EARS -> Icons.Rounded.NewReleases
    ProfileTrait.ON_REPEAT -> Icons.Rounded.RepeatOne
    ProfileTrait.PATIENT -> Icons.Rounded.HourglassBottom
    ProfileTrait.QUICK_SKIPPER -> Icons.Rounded.FastForward
}

internal fun profileTraitName(context: Context, fact: ProfileTraitFact): String = when (fact.trait) {
    ProfileTrait.ON_A_STREAK -> context.getString(R.string.profile_trait_streak)
    ProfileTrait.DAILY_RITUAL -> context.getString(R.string.profile_trait_daily_ritual)
    ProfileTrait.MARATHON -> context.getString(R.string.profile_trait_marathon)
    ProfileTrait.ON_THE_RISE -> context.getString(R.string.profile_trait_on_the_rise)
    ProfileTrait.AUDIOPHILE -> context.getString(R.string.profile_trait_audiophile)
    ProfileTrait.LOSSLESS_PURIST -> context.getString(R.string.profile_trait_lossless_purist)
    ProfileTrait.NIGHT_OWL -> context.getString(R.string.profile_trait_night_owl)
    ProfileTrait.EARLY_BIRD -> context.getString(R.string.profile_trait_early_bird)
    ProfileTrait.DAYTIME -> context.getString(R.string.profile_trait_daytime)
    ProfileTrait.SUNSET -> context.getString(R.string.profile_trait_sunset)
    ProfileTrait.WEEKENDER -> context.getString(R.string.profile_trait_weekender)
    ProfileTrait.WORKDAY -> context.getString(R.string.profile_trait_workday)
    ProfileTrait.LOYAL -> context.getString(R.string.profile_trait_loyal)
    ProfileTrait.DEVOTEE -> context.getString(R.string.profile_trait_devotee, fact.subject)
    ProfileTrait.EXPLORER -> context.getString(R.string.profile_trait_explorer)
    ProfileTrait.SONG_HUNTER -> context.getString(R.string.profile_trait_song_hunter)
    ProfileTrait.ECLECTIC -> context.getString(R.string.profile_trait_eclectic)
    ProfileTrait.THROWBACK -> context.getString(R.string.profile_trait_throwback)
    ProfileTrait.FRESH_EARS -> context.getString(R.string.profile_trait_fresh_ears)
    ProfileTrait.ON_REPEAT -> context.getString(R.string.profile_trait_on_repeat)
    ProfileTrait.PATIENT -> context.getString(R.string.profile_trait_patient)
    ProfileTrait.QUICK_SKIPPER -> context.getString(R.string.profile_trait_quick_skipper)
}

internal fun profileTraitLine(
    context: Context,
    traits: List<ProfileTraitFact>,
    count: Int = 2,
): String? = if (traits.isEmpty()) {
    null
} else {
    traits.take(count).joinToString(" · ") { profileTraitName(context, it) }
}

internal fun profileTraitBody(context: Context, fact: ProfileTraitFact): String {
    val share = profilePercent(context, fact.share)
    return when (fact.trait) {
        ProfileTrait.ON_A_STREAK -> context.resources.getQuantityString(
            R.plurals.profile_trait_streak_body,
            fact.count,
            fact.count,
        )
        ProfileTrait.DAILY_RITUAL -> context.getString(R.string.profile_trait_daily_ritual_body, share)
        ProfileTrait.MARATHON -> context.getString(
            R.string.profile_trait_marathon_body,
            profileDuration(context, fact.count.toLong() * 60_000L),
        )
        ProfileTrait.ON_THE_RISE -> context.getString(R.string.profile_trait_on_the_rise_body, share)
        ProfileTrait.AUDIOPHILE -> context.getString(R.string.profile_trait_audiophile_body, share)
        ProfileTrait.LOSSLESS_PURIST -> context.getString(R.string.profile_trait_lossless_purist_body, share)
        ProfileTrait.NIGHT_OWL -> context.getString(R.string.profile_trait_night_owl_body, share)
        ProfileTrait.EARLY_BIRD -> context.getString(R.string.profile_trait_early_bird_body, share)
        ProfileTrait.DAYTIME -> context.getString(R.string.profile_trait_daytime_body, share)
        ProfileTrait.SUNSET -> context.getString(R.string.profile_trait_sunset_body, share)
        ProfileTrait.WEEKENDER -> context.getString(R.string.profile_trait_weekender_body, share)
        ProfileTrait.WORKDAY -> context.getString(R.string.profile_trait_workday_body, share)
        ProfileTrait.LOYAL -> context.getString(R.string.profile_trait_loyal_body, fact.subject, share)
        ProfileTrait.DEVOTEE -> context.getString(R.string.profile_trait_devotee_body, share, fact.subject)
        ProfileTrait.EXPLORER -> context.resources.getQuantityString(
            R.plurals.profile_trait_explorer_body,
            fact.count,
            fact.count,
        )
        ProfileTrait.SONG_HUNTER -> context.resources.getQuantityString(
            R.plurals.profile_trait_song_hunter_body,
            fact.count,
            fact.count,
        )
        ProfileTrait.ECLECTIC -> context.getString(R.string.profile_trait_eclectic_body, fact.count, share)
        ProfileTrait.THROWBACK -> context.getString(R.string.profile_trait_throwback_body, share)
        ProfileTrait.FRESH_EARS -> context.getString(R.string.profile_trait_fresh_ears_body, share)
        ProfileTrait.ON_REPEAT -> context.resources.getQuantityString(
            R.plurals.profile_trait_on_repeat_body,
            fact.count,
            fact.subject,
            fact.count,
        )
        ProfileTrait.PATIENT -> context.getString(R.string.profile_trait_patient_body, share)
        ProfileTrait.QUICK_SKIPPER -> context.getString(R.string.profile_trait_quick_skipper_body, share)
    }
}

internal fun profileTasteLine(context: Context, overview: ProfileOverview): String? {
    if (overview.genres.isEmpty() || overview.genreMs <= 0L) return null
    val names = overview.genres.take(3).map { it.name }
    val leads = overview.genres.first().ms * 2L >= overview.genreMs
    return when {
        names.size == 1 -> context.getString(R.string.profile_taste_mostly, names.first())
        leads -> context.getString(
            R.string.profile_taste_mostly_with,
            names.first(),
            names.drop(1).joinToString(", "),
        )
        else -> context.getString(R.string.profile_taste_mix, names.joinToString(", "))
    }
}

internal fun profileQualityName(context: Context, tier: ProfileQuality): String = when (tier) {
    ProfileQuality.HI_RES -> context.getString(R.string.profile_quality_hi_res)
    ProfileQuality.LOSSLESS -> context.getString(R.string.profile_quality_lossless)
    ProfileQuality.LOSSY -> context.getString(R.string.profile_quality_lossy)
}

internal fun profileDaypartName(context: Context, part: ProfileDaypart): String = when (part) {
    ProfileDaypart.MORNING -> context.getString(R.string.profile_daypart_morning)
    ProfileDaypart.AFTERNOON -> context.getString(R.string.profile_daypart_afternoon)
    ProfileDaypart.EVENING -> context.getString(R.string.profile_daypart_evening)
    ProfileDaypart.NIGHT -> context.getString(R.string.profile_daypart_night)
}

/** Concise one-line subtitle shown inside the Settings Profile card. */
internal fun profileSettingsCardSubtitle(context: Context, snapshot: ProfileSnapshot): String {
    val leadTrait = snapshot.traits.firstOrNull()?.let { profileTraitName(context, it) }
    val topGenres = snapshot.overview.genres.take(2).joinToString(" & ") { it.name }
    val combined = listOfNotNull(
        leadTrait?.takeIf { it.isNotBlank() },
        topGenres.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    return combined.ifEmpty { context.getString(R.string.profile_edit_subtitle) }
}
