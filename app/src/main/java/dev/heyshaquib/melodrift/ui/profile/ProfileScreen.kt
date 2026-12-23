package dev.heyshaquib.melodrift.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.model.CARD_ART_PX
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.data.profile.LocalProfile
import dev.heyshaquib.melodrift.data.profile.ProfileAlbumStat
import dev.heyshaquib.melodrift.data.profile.ProfileArtistStat
import dev.heyshaquib.melodrift.data.profile.ProfileHabits
import dev.heyshaquib.melodrift.data.profile.ProfileOverview
import dev.heyshaquib.melodrift.data.profile.ProfileQuality
import dev.heyshaquib.melodrift.data.profile.ProfileRhythm
import dev.heyshaquib.melodrift.data.profile.ProfileSnapshot
import dev.heyshaquib.melodrift.data.profile.ProfileSound
import dev.heyshaquib.melodrift.data.profile.ProfileTrackStat
import dev.heyshaquib.melodrift.data.profile.ProfileTraitFact
import dev.heyshaquib.melodrift.data.profile.profileArtistsForHalf
import dev.heyshaquib.melodrift.playback.PlaybackPosition
import dev.heyshaquib.melodrift.ui.components.ProfileAvatar
import dev.heyshaquib.melodrift.ui.components.SearchPlayingBars
import dev.heyshaquib.melodrift.ui.components.thumbnailBorder
import dev.heyshaquib.melodrift.ui.icons.SfIcons
import dev.heyshaquib.melodrift.ui.screens.RowDivider
import dev.heyshaquib.melodrift.ui.screens.SettingsGroup
import dev.heyshaquib.melodrift.ui.screens.SettingsPageTitle
import dev.heyshaquib.melodrift.ui.screens.SettingsRow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private data class ChartPart(
    val label: String,
    val ms: Long,
    val color: Color,
)

private data class ShelfTileModel(
    val artworkUrl: String?,
    val title: String,
    val detail: String,
    val onClick: () -> Unit,
)

@Composable
fun ProfileScreen(
    profile: LocalProfile,
    snapshot: ProfileSnapshot,
    loading: Boolean,
    playerSong: Song?,
    isPlaying: Boolean,
    playbackPosition: PlaybackPosition,
    playbackDurationMs: Long,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onEditProfile: () -> Unit,
    onOpenArtist: (id: String?, name: String, artworkUrl: String?) -> Unit,
    onOpenAlbum: (id: String?, title: String, artist: String, artworkUrl: String?) -> Unit,
    onPlayTrack: (ProfileTrackStat) -> Unit,
    onOpenReplay: () -> Unit,
    onShareProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val overview = snapshot.overview
    val rhythm = snapshot.rhythm
    val traits = snapshot.traits
    val heard = overview.hasListening

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "title") {
            SettingsPageTitle(stringResource(R.string.profile_title))
        }
        item(key = "hero") {
            ProfileHeroHeader(
                profile = profile,
                overview = if (heard) overview else null,
                traits = if (heard) traits else emptyList(),
                onEditProfile = onEditProfile,
            )
        }
        if (playerSong != null) {
            item(key = "now_playing") {
                ProfileNowPlayingSection(
                    song = playerSong,
                    isPlaying = isPlaying,
                    position = playbackPosition,
                    durationMs = playbackDurationMs,
                )
            }
        }

        if (!heard) {
            item(key = "empty_state") {
                if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    ProfileEmptyCard()
                }
            }
        } else {
            item(key = "all_time") { ProfileAllTimeSection(overview) }
            item(key = "last_30_days") { ProfileRecentSection(overview) }
            if (overview.habits.months.count { it > 0L } > 1) {
                item(key = "last_12_months") { ProfileMonthsSection(overview.habits.months) }
            }
            if (traits.isNotEmpty()) {
                item(key = "traits") { ProfileTraitsSection(traits) }
            }
            item(key = "taste") { ProfileTasteSection(overview) }
            if (overview.sound.decades.isNotEmpty()) {
                item(key = "decades") { ProfileDecadesSection(overview.sound) }
            }
            if (overview.sound.qualityMs > 0L) {
                item(key = "sound") { ProfileSoundSection(overview.sound) }
            }
            item(key = "habits") { ProfileHabitsSection(overview) }
            if (!rhythm.isEmpty && rhythm.peakHour != null && rhythm.dominantDaypart != null) {
                item(key = "time_of_day") { ProfileTimeOfDaySection(rhythm) }
            }
            if (overview.allTime.topArtists.isNotEmpty()) {
                item(key = "top_artists") {
                    ProfileTopArtistsSection(
                        artists = overview.allTime.topArtists,
                        onOpenArtist = onOpenArtist,
                    )
                }
            }
            if (overview.allTime.topAlbums.isNotEmpty()) {
                item(key = "top_albums") {
                    ProfileTopAlbumsSection(
                        albums = overview.allTime.topAlbums,
                        onOpenAlbum = onOpenAlbum,
                    )
                }
            }
            if (overview.allTime.topTracks.isNotEmpty()) {
                item(key = "top_tracks") {
                    ProfileTopTracksSection(
                        tracks = overview.allTime.topTracks.take(5),
                        onPlayTrack = onPlayTrack,
                    )
                }
            }
        }

        item(key = "collection") {
            ProfileCollectionSection(overview)
        }

        item(key = "actions") {
            SettingsGroup(topSpacing = 22.dp) {
                SettingsRow(
                    icon = SfIcons.BarChart,
                    title = stringResource(R.string.replay),
                    onClick = onOpenReplay,
                )
                if (heard) {
                    RowDivider()
                    SettingsRow(
                        icon = Icons.Rounded.IosShare,
                        title = stringResource(R.string.profile_share),
                        onClick = onShareProfile,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileHeroHeader(
    profile: LocalProfile,
    overview: ProfileOverview?,
    traits: List<ProfileTraitFact>,
    onEditProfile: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = remember(context) { currentLocale(context) }
    val name = profile.name.trim()
    val traitSummary = remember(traits, locale) { profileTraitLine(context, traits) }
    val taste = remember(overview, locale) { overview?.let { profileTasteLine(context, it) } }
    val sinceLabel = remember(overview?.since, locale, resources) {
        overview?.since?.let { date ->
            val monthYear = date.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
            resources.getString(R.string.profile_listening_since, monthYear)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProfileAvatar(
            name = profile.name,
            photoFile = profile.photoFile,
            size = 112.dp,
            showSettingsGearFallback = false,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = name.ifEmpty { stringResource(R.string.profile_set_up) },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!traitSummary.isNullOrBlank() && traits.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = profileTraitIcon(traits.first().trait),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = traitSummary,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!taste.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = taste,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (!sinceLabel.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = sinceLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onEditProfile) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.profile_edit_action))
        }
    }
}

@Composable
private fun ProfileNowPlayingSection(
    song: Song,
    isPlaying: Boolean,
    position: PlaybackPosition,
    durationMs: Long,
) {
    SettingsGroup(
        header = stringResource(R.string.profile_now_playing),
        topSpacing = 12.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(56.dp)) {
                    ProfileArtworkTile(
                        artworkUrl = song.thumbnailUrl,
                        size = 56.dp,
                        round = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isPlaying) {
                        SearchPlayingBars(Modifier.align(Alignment.Center))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = song.artist.trim().ifEmpty { stringResource(R.string.unknown_artist) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            ProfileNowPlayingProgress(position = position, durationMs = durationMs)
        }
    }
}

@Composable
private fun ProfileNowPlayingProgress(
    position: PlaybackPosition,
    durationMs: Long,
) {
    val safeDuration = durationMs.coerceAtLeast(0L)
    val rawPos = position.positionMs.coerceAtLeast(0L)
    val clamped = if (safeDuration > 0L) rawPos.coerceAtMost(safeDuration) else rawPos
    val elapsedText = formatClockDuration(clamped)
    val totalText = if (safeDuration > 0L) formatClockDuration(safeDuration) else ""
    val a11yLabel = if (totalText.isEmpty()) {
        elapsedText
    } else {
        stringResource(R.string.profile_now_playing_progress, elapsedText, totalText)
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = a11yLabel },
        ) {
            if (safeDuration > 0L) {
                val fraction = (clamped.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.22f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = elapsedText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (totalText.isNotEmpty()) {
                    Text(
                        text = totalText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileEmptyCard() {
    SettingsGroup(topSpacing = 16.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Insights,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = stringResource(R.string.profile_listening_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileAllTimeSection(overview: ProfileOverview) {
    val context = LocalContext.current
    val all = overview.allTime
    val activeDaysText = pluralStringResource(
        R.plurals.profile_days_count,
        all.activeDays,
        profileCount(context, all.activeDays),
    )
    val streakText = pluralStringResource(
        R.plurals.profile_days_count,
        overview.habits.currentStreak,
        profileCount(context, overview.habits.currentStreak),
    )
    val longestText = pluralStringResource(
        R.plurals.profile_days_count,
        all.longestStreak,
        profileCount(context, all.longestStreak),
    )
    ProfileStatGrid(
        header = stringResource(R.string.profile_all_time),
        stats = listOf(
            profileDuration(context, all.totalMs) to stringResource(R.string.profile_stat_listening),
            profileCount(context, all.distinctSongs) to stringResource(R.string.profile_stat_songs),
            profileCount(context, all.distinctArtists) to stringResource(R.string.profile_stat_artists),
            activeDaysText to stringResource(R.string.profile_stat_active_days),
            streakText to stringResource(R.string.profile_stat_streak),
            longestText to stringResource(R.string.profile_stat_longest_streak),
        ),
    )
}

@Composable
private fun ProfileRecentSection(overview: ProfileOverview) {
    val context = LocalContext.current
    val locale = remember(context) { currentLocale(context) }
    val month = overview.month
    val days = overview.habits.recent
    val today = remember { LocalDate.now() }
    val first = remember(today, days.size) {
        today.minusDays((days.size - 1).coerceAtLeast(0).toLong())
    }
    val formatter = remember(locale) { DateTimeFormatter.ofPattern("MMM d", locale) }
    val found = month.newArtists

    SettingsGroup(header = stringResource(R.string.profile_last_30_days)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Text(
                text = profileDuration(context, month.totalMs),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            month.changePercent?.let { delta ->
                Spacer(Modifier.height(2.dp))
                val deltaText = when {
                    delta > 0 -> stringResource(R.string.profile_delta_more, delta)
                    delta < 0 -> stringResource(R.string.profile_delta_less, -delta)
                    else -> stringResource(R.string.profile_delta_same)
                }
                Text(
                    text = deltaText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            ProfileBarChart(
                values = days,
                height = 56.dp,
                gap = 3.dp,
                a11yDescription = stringResource(R.string.profile_recent_chart),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = first.format(formatter),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = today.format(formatter),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (found.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                val preview = (found.take(3) + if (found.size > 3) listOf("+${found.size - 3}") else emptyList())
                    .joinToString(", ")
                ProfileFactRow(
                    label = stringResource(R.string.profile_new_artists_label),
                    value = preview,
                )
            }
        }
    }
}

@Composable
private fun ProfileMonthsSection(months: List<Long>) {
    val context = LocalContext.current
    val locale = remember(context) { currentLocale(context) }
    val currentYm = remember { YearMonth.now() }
    val bestIndex = remember(months) {
        var best = 0
        for (i in 1 until months.size) {
            if (months[i] > months[best]) best = i
        }
        best
    }
    val ymAt: (Int) -> YearMonth = { index ->
        currentYm.minusMonths((months.size - 1 - index).toLong())
    }
    val shortLabels = remember(months.size, locale) {
        List(months.size) { index ->
            ymAt(index).month.getDisplayName(TextStyle.NARROW, locale)
        }
    }
    val bestMonthLabel = remember(bestIndex, months, locale) {
        val ym = ymAt(bestIndex)
        val monthName = DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(ym)
        "$monthName · ${profileDuration(context, months[bestIndex])}"
    }

    SettingsGroup(header = stringResource(R.string.profile_last_12_months)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            ProfileBarChart(
                values = months,
                height = 72.dp,
                gap = 6.dp,
                labels = shortLabels,
                a11yDescription = stringResource(R.string.profile_month_chart),
            )
            Spacer(Modifier.height(12.dp))
            ProfileFactRow(
                label = stringResource(R.string.profile_best_month),
                value = bestMonthLabel,
            )
        }
    }
}

@Composable
private fun ProfileTraitsSection(traits: List<ProfileTraitFact>) {
    val context = LocalContext.current
    SettingsGroup(header = stringResource(R.string.profile_traits)) {
        traits.forEachIndexed { index, fact ->
            if (index > 0) RowDivider()
            SettingsRow(
                icon = profileTraitIcon(fact.trait),
                title = profileTraitName(context, fact),
                subtitle = profileTraitBody(context, fact),
            )
        }
    }
}

@Composable
private fun ProfileTasteSection(overview: ProfileOverview) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val outlineColor = MaterialTheme.colorScheme.outline
    val genres = overview.genres.take(6)
    val total = overview.genreMs
    val other = (total - genres.sumOf { it.ms }).coerceAtLeast(0L)
    val parts = buildList {
        genres.forEachIndexed { index, genre ->
            add(ChartPart(genre.name, genre.ms, profileChartColor(isDark, index, outlineColor)))
        }
        if (other > 0L) {
            add(ChartPart(stringResource(R.string.profile_taste_other), other, outlineColor))
        }
    }

    SettingsGroup(header = stringResource(R.string.profile_taste)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            if (parts.isEmpty() || total <= 0L) {
                Text(
                    text = stringResource(R.string.profile_taste_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                ProfilePartsChart(
                    parts = parts,
                    total = total,
                    a11yLabel = stringResource(R.string.profile_taste_chart),
                    note = stringResource(R.string.profile_taste_note),
                )
            }
        }
    }
}

@Composable
private fun ProfileDecadesSection(sound: ProfileSound) {
    val era = sound.era ?: return
    val context = LocalContext.current
    val firstMin = sound.decades.first().decade
    val last = sound.decades.last().decade
    val first = max(firstMin, last - 70)
    val times = sound.decades.associate { it.decade to it.ms }
    val decades = (first..last step 10).toList()
    val eraName = stringResource(R.string.profile_decade, era.decade.toString())
    val eraShare = profilePercent(context, era.ms.toDouble() / sound.decadeMs.coerceAtLeast(1L))
    val shortLabels = decades.map { d ->
        stringResource(R.string.profile_decade, (d % 100).toString().padStart(2, '0'))
    }

    SettingsGroup(header = stringResource(R.string.profile_decades)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            if (decades.size > 1) {
                ProfileBarChart(
                    values = decades.map { times[it] ?: 0L },
                    height = 72.dp,
                    gap = 8.dp,
                    labels = shortLabels,
                    a11yDescription = stringResource(R.string.profile_decade_chart, eraName),
                )
                Spacer(Modifier.height(12.dp))
            }
            ProfileFactRow(
                label = stringResource(R.string.profile_era),
                value = "$eraName · $eraShare",
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.profile_decades_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileSoundSection(sound: ProfileSound) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val outlineColor = MaterialTheme.colorScheme.outline
    val parts = ProfileQuality.entries.mapNotNull { tier ->
        val ms = sound.quality[tier] ?: 0L
        if (ms > 0L) {
            ChartPart(
                label = profileQualityName(context, tier),
                ms = ms,
                color = profileQualityColor(isDark, tier, outlineColor),
            )
        } else {
            null
        }
    }
    if (parts.isEmpty() || sound.qualityMs <= 0L) return
    val topFormat = sound.formats.firstOrNull()

    SettingsGroup(header = stringResource(R.string.profile_sound)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            ProfilePartsChart(
                parts = parts,
                total = sound.qualityMs,
                a11yLabel = stringResource(R.string.profile_sound_chart),
                note = stringResource(R.string.profile_sound_note),
                footer = {
                    if (topFormat != null) {
                        Spacer(Modifier.height(6.dp))
                        val pct = profilePercent(
                            context,
                            topFormat.ms.toDouble() / sound.qualityMs.coerceAtLeast(1L),
                        )
                        ProfileFactRow(
                            label = stringResource(R.string.profile_top_format),
                            value = "${topFormat.name} · $pct",
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun ProfileHabitsSection(overview: ProfileOverview) {
    val context = LocalContext.current
    val locale = remember(context) { currentLocale(context) }
    val all = overview.allTime
    val habits = overview.habits
    val weekdayLabels = remember(locale) {
        DayOfWeek.entries.map { it.getDisplayName(TextStyle.SHORT, locale) }
    }
    val favDayName = all.favoriteWeekday?.let {
        DayOfWeek.of(it).getDisplayName(TextStyle.FULL, locale)
    }
    val dateFormat = remember(locale) { DateTimeFormatter.ofPattern("MMM d, yyyy", locale) }

    SettingsGroup(header = stringResource(R.string.profile_habits)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            ProfileBarChart(
                values = habits.weekdays,
                height = 72.dp,
                gap = 8.dp,
                labels = weekdayLabels,
                a11yDescription = favDayName?.let { stringResource(R.string.profile_weekday_chart, it) },
            )
            Spacer(Modifier.height(12.dp))
            if (favDayName != null) {
                ProfileFactRow(
                    label = stringResource(R.string.profile_favorite_day),
                    value = favDayName,
                )
            }
            all.peakDay?.let { peak ->
                ProfileFactRow(
                    label = stringResource(R.string.profile_peak_day),
                    value = "${peak.format(dateFormat)} · ${profileDuration(context, all.peakDayMs)}",
                )
            }
            ProfileFactRow(
                label = stringResource(R.string.profile_average_day),
                value = profileDuration(context, habits.averageMs),
            )
            all.replay?.let { replay ->
                ProfileFactRow(
                    label = stringResource(R.string.profile_replay_title),
                    value = replay.track.title,
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.profile_replay_day_count,
                        replay.plays,
                        replay.plays,
                        replay.day.format(dateFormat),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProfileTimeOfDaySection(rhythm: ProfileRhythm) {
    val context = LocalContext.current
    val locale = remember(context) { currentLocale(context) }
    val peak = rhythm.peakHour ?: return
    val part = rhythm.dominantDaypart ?: return
    val hourFormatter = remember(locale) { DateTimeFormatter.ofPattern("j", locale) }
    fun hourLabel(h: Int): String =
        LocalDate.now().atTime(h, 0).format(hourFormatter)

    val labelStyle = MaterialTheme.typography.labelSmall
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    SettingsGroup(header = stringResource(R.string.profile_time_of_day)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            ProfileBarChart(
                values = rhythm.hours.map { it.toLong() },
                height = 64.dp,
                gap = 2.dp,
                a11yDescription = stringResource(R.string.profile_hour_chart, hourLabel(peak)),
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for (h in listOf(0, 6, 12, 18, 0)) {
                    Text(text = hourLabel(h), style = labelStyle, color = mutedColor)
                }
            }
            Spacer(Modifier.height(12.dp))
            ProfileFactRow(
                label = stringResource(R.string.profile_most_active),
                value = profileDaypartName(context, part),
            )
            ProfileFactRow(
                label = stringResource(R.string.profile_peak_hour),
                value = hourLabel(peak),
            )
            ProfileFactRow(
                label = stringResource(R.string.profile_not_skipped),
                value = profilePercent(context, rhythm.throughShare),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = pluralStringResource(
                    R.plurals.profile_rhythm_note,
                    rhythm.totalSessions,
                    rhythm.totalSessions,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor,
            )
        }
    }
}

@Composable
private fun ProfileTopArtistsSection(
    artists: List<ProfileArtistStat>,
    onOpenArtist: (id: String?, name: String, artworkUrl: String?) -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        ProfileSectionHeader(stringResource(R.string.top_artists))
        ProfileArtworkShelf(
            round = true,
            tiles = artists.take(6).map { artist ->
                ShelfTileModel(
                    artworkUrl = artist.artworkUrl,
                    title = artist.name,
                    detail = profileDuration(context, artist.ms),
                    onClick = { onOpenArtist(artist.artistId, artist.name, artist.artworkUrl) },
                )
            },
        )
        if (artists.size >= 3) {
            val half = remember(artists) { profileArtistsForHalf(artists) }
            Text(
                text = pluralStringResource(R.plurals.profile_artists_half, half, half),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
            )
        }
    }
}

@Composable
private fun ProfileTopAlbumsSection(
    albums: List<ProfileAlbumStat>,
    onOpenAlbum: (id: String?, title: String, artist: String, artworkUrl: String?) -> Unit,
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        ProfileSectionHeader(stringResource(R.string.profile_top_albums))
        ProfileArtworkShelf(
            round = false,
            tiles = albums.take(6).map { album ->
                ShelfTileModel(
                    artworkUrl = album.artworkUrl,
                    title = album.title,
                    detail = album.artist.trim().ifEmpty { profileDuration(context, album.ms) },
                    onClick = { onOpenAlbum(album.albumId, album.title, album.artist, album.artworkUrl) },
                )
            },
        )
    }
}

@Composable
private fun ProfileTopTracksSection(
    tracks: List<ProfileTrackStat>,
    onPlayTrack: (ProfileTrackStat) -> Unit,
) {
    val context = LocalContext.current
    SettingsGroup(header = stringResource(R.string.top_songs)) {
        tracks.forEachIndexed { index, track ->
            if (index > 0) RowDivider()
            val playsText = if (track.plays > 0) {
                pluralStringResource(R.plurals.profile_plays_count, track.plays, track.plays)
            } else {
                null
            }
            val artistLabel = track.artist.trim().ifEmpty { stringResource(R.string.unknown_artist) }
            val subText = listOfNotNull(artistLabel, playsText).joinToString(" · ")
            SettingsRow(
                iconContent = {
                    ProfileArtworkTile(
                        artworkUrl = track.artworkUrl,
                        size = 48.dp,
                        round = false,
                    )
                },
                title = track.title,
                subtitle = subText,
                onClick = { onPlayTrack(track) },
                trailing = {
                    Text(
                        text = profileDuration(context, track.ms),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
    }
}

@Composable
private fun ProfileCollectionSection(overview: ProfileOverview) {
    val context = LocalContext.current
    val c = overview.collection
    ProfileStatGrid(
        header = stringResource(R.string.profile_collection),
        stats = listOf(
            profileCount(context, c.songCount) to stringResource(R.string.songs),
            profileCount(context, c.albumCount) to stringResource(R.string.profile_stat_albums),
            profileCount(context, c.genreCount) to stringResource(R.string.profile_collection_genres),
            profileCount(context, c.likedCount) to stringResource(R.string.profile_collection_loved),
            profileCount(context, c.playlistCount) to stringResource(R.string.profile_collection_playlists),
            profileCount(context, c.artistCount) to stringResource(R.string.artists),
        ),
    )
}

@Composable
private fun ProfileSectionHeader(title: String) {
    Text(
        text = title.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 26.dp, bottom = 8.dp),
    )
}

@Composable
private fun ProfileStatGrid(
    header: String,
    stats: List<Pair<String, String>>,
) {
    SettingsGroup(header = header) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            val columns = if (maxWidth >= 460.dp) 3 else 2
            Column {
                val rows = stats.chunked(columns)
                rows.forEachIndexed { rowIndex, rowItems ->
                    if (rowIndex > 0) Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        for (col in 0 until columns) {
                            val item = rowItems.getOrNull(col)
                            if (item != null) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.first,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = item.second,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileBarChart(
    values: List<Long>,
    height: Dp,
    gap: Dp,
    labels: List<String>? = null,
    a11yDescription: String? = null,
) {
    val peak = values.maxOrNull() ?: 0L
    val colors = MaterialTheme.colorScheme
    val stubFraction = with(LocalDensity.current) { (2.dp / height).coerceAtLeast(0.03f) }
    val minFilledFraction = with(LocalDensity.current) { (3.dp / height).coerceAtLeast(0.05f) }
    val cornerRadius = if (gap >= 6.dp) 4.dp else 2.dp
    val barShape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (a11yDescription != null) {
                    Modifier.semantics { contentDescription = a11yDescription }
                } else {
                    Modifier
                },
            ),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEachIndexed { index, value ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(height),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val fraction = if (value <= 0L || peak <= 0L) {
                        stubFraction
                    } else {
                        (value.toFloat() / peak.toFloat()).coerceIn(minFilledFraction, 1f)
                    }
                    val barColor = when {
                        value <= 0L -> colors.onSurfaceVariant.copy(alpha = 0.16f)
                        value == peak -> colors.primary
                        else -> colors.secondary
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fraction)
                            .clip(barShape)
                            .background(barColor),
                    )
                }
                if (labels != null && index < labels.size) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = labels[index],
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfilePartsChart(
    parts: List<ChartPart>,
    total: Long,
    a11yLabel: String,
    note: String? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val safeTotal = total.coerceAtLeast(1L)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(RoundedCornerShape(7.dp))
                .semantics { contentDescription = a11yLabel },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            parts.forEach { part ->
                val weight = ((part.ms.toDouble() * 1000.0) / safeTotal.toDouble())
                    .toFloat()
                    .coerceIn(1f, 1000f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .fillMaxHeight()
                        .background(part.color),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        parts.forEach { part ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(part.color),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = part.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = profileDuration(context, part.ms),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = profilePercent(context, part.ms.toDouble() / safeTotal.toDouble()),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(46.dp),
                )
            }
        }
        footer?.invoke()
        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileFactRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.48f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.52f),
        )
    }
}

@Composable
private fun ProfileArtworkShelf(
    round: Boolean,
    tiles: List<ShelfTileModel>,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        val gap = 12.dp
        val columns = when {
            maxWidth >= 760.dp -> 6
            maxWidth >= 560.dp -> 5
            maxWidth >= 420.dp -> 4
            else -> 3
        }
        val tileSize = min(((maxWidth - gap * (columns - 1)) / columns).value, 168f).dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap),
        ) {
            tiles.take(columns).forEach { tile ->
                Column(
                    modifier = Modifier
                        .width(tileSize)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = tile.onClick),
                    horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    ProfileArtworkTile(
                        artworkUrl = tile.artworkUrl,
                        size = tileSize,
                        round = round,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tile.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = if (round) TextAlign.Center else TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = tile.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = if (round) TextAlign.Center else TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileArtworkTile(
    artworkUrl: String?,
    size: Dp,
    round: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = if (round) CircleShape else RoundedCornerShape(if (size >= 64.dp) 12.dp else 8.dp)
    val resolvedUrl = remember(artworkUrl) { artworkUrl?.artworkAt(CARD_ART_PX) }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .thumbnailBorder(shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (round) Icons.Rounded.Person else Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size * 0.44f),
        )
        if (!resolvedUrl.isNullOrBlank()) {
            AsyncImage(
                model = resolvedUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
