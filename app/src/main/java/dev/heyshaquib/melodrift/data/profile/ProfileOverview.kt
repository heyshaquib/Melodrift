package dev.heyshaquib.melodrift.data.profile

import androidx.compose.runtime.Immutable
import dev.heyshaquib.melodrift.data.stats.ListeningRhythmStore
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import dev.heyshaquib.melodrift.data.stats.NameEntry
import dev.heyshaquib.melodrift.data.stats.RhythmEntry
import dev.heyshaquib.melodrift.data.stats.RhythmKind
import dev.heyshaquib.melodrift.data.stats.StoredBucket
import dev.heyshaquib.melodrift.data.stats.TrackEntry
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

@Immutable
data class ProfileGenre(
    val name: String,
    val ms: Long,
)

@Immutable
data class ProfileDecade(
    val decade: Int,
    val ms: Long,
)

@Immutable
data class ProfileFormat(
    val name: String,
    val ms: Long,
)

enum class ProfileQuality {
    HI_RES,
    LOSSLESS,
    LOSSY,
}

@Immutable
data class ProfileSound(
    val decades: List<ProfileDecade> = emptyList(),
    val decadeMs: Long = 0L,
    val quality: Map<ProfileQuality, Long> = emptyMap(),
    val qualityMs: Long = 0L,
    val formats: List<ProfileFormat> = emptyList(),
    val recentMs: Long = 0L,
) {
    /** Share (0.0..1.0) of dated listening released strictly before [year]. */
    fun before(year: Int): Double {
        if (decadeMs <= 0L) return 0.0
        val old = decades.filter { it.decade < year }.sumOf { it.ms }
        return old.toDouble() / decadeMs.toDouble()
    }

    /** Decade with the most listening time, if any. */
    val era: ProfileDecade?
        get() = decades.maxByOrNull { it.ms }

    /** Share (0.0..1.0) of known-quality listening in [tier]. */
    fun share(tier: ProfileQuality): Double =
        if (qualityMs <= 0L) 0.0 else (quality[tier] ?: 0L).toDouble() / qualityMs.toDouble()
}

enum class ProfileDaypart(val startHour: Int, val endHour: Int) {
    MORNING(5, 12),
    AFTERNOON(12, 17),
    EVENING(17, 21),
    NIGHT(21, 5);

    companion object {
        fun of(hour: Int): ProfileDaypart {
            val h = ((hour % 24) + 24) % 24
            return entries.first { part ->
                if (part.startHour < part.endHour) {
                    h >= part.startHour && h < part.endHour
                } else {
                    h >= part.startHour || h < part.endHour
                }
            }
        }
    }
}

@Immutable
data class ProfileRhythm(
    val hours: List<Int> = List(24) { 0 },
    val playedThrough: Int = 0,
    val skipped: Int = 0,
    val sinceMs: Long? = null,
) {
    val totalSessions: Int get() = playedThrough + skipped
    val isEmpty: Boolean get() = totalSessions < ENOUGH_SESSIONS

    val throughShare: Double
        get() = if (totalSessions == 0) 0.0 else playedThrough.toDouble() / totalSessions.toDouble()

    val dayparts: Map<ProfileDaypart, Int>
        get() {
            val counts = ProfileDaypart.entries.associateWithTo(LinkedHashMap()) { 0 }
            hours.forEachIndexed { hour, count ->
                val part = ProfileDaypart.of(hour)
                counts[part] = (counts[part] ?: 0) + count
            }
            return counts
        }

    val dominantDaypart: ProfileDaypart?
        get() = if (playedThrough <= 0) null else dayparts.entries.maxByOrNull { it.value }?.key

    val peakHour: Int?
        get() {
            if (playedThrough <= 0 || hours.isEmpty()) return null
            var best = 0
            for (h in 1 until hours.size) {
                if (hours[h] > hours[best]) best = h
            }
            return best
        }

    companion object {
        const val ENOUGH_SESSIONS = 20

        fun of(entries: Iterable<RhythmEntry>): ProfileRhythm {
            val hours = IntArray(24)
            var through = 0
            var skipped = 0
            var earliest: Long? = null
            for (entry in entries) {
                when (entry.kind) {
                    RhythmKind.PLAYED_THROUGH -> {
                        if (entry.hour in 0..23) hours[entry.hour]++
                        through++
                    }
                    RhythmKind.SKIPPED -> skipped++
                }
                if (earliest == null || entry.atMs < earliest) earliest = entry.atMs
            }
            return ProfileRhythm(
                hours = hours.toList(),
                playedThrough = through,
                skipped = skipped,
                sinceMs = earliest,
            )
        }
    }
}

@Immutable
data class ProfileHabits(
    val currentStreak: Int = 0,
    val weekdays: List<Long> = List(7) { 0L },
    val averageMs: Long = 0L,
    val recent: List<Long> = List(RECENT_DAYS) { 0L },
    val months: List<Long> = List(RECENT_MONTHS) { 0L },
) {
    companion object {
        const val RECENT_DAYS = 30
        const val RECENT_MONTHS = 12

        fun of(days: Map<LocalDate, Long>, today: LocalDate = LocalDate.now()): ProfileHabits {
            fun msOn(day: LocalDate): Long = days[day] ?: 0L

            // A day with no plays yet does not break a streak still alive yesterday.
            var cursor = if (msOn(today) > 0L) today else today.minusDays(1)
            var streak = 0
            while (msOn(cursor) > 0L) {
                streak++
                cursor = cursor.minusDays(1)
            }

            val weekdays = LongArray(7)
            val months = LongArray(RECENT_MONTHS)
            var total = 0L
            var active = 0
            for ((day, ms) in days) {
                if (ms <= 0L) continue
                weekdays[day.dayOfWeek.value - 1] += ms
                total += ms
                active++
                val monthsBack = (today.year - day.year) * 12 + (today.monthValue - day.monthValue)
                if (monthsBack in 0 until RECENT_MONTHS) {
                    months[RECENT_MONTHS - 1 - monthsBack] += ms
                }
            }

            return ProfileHabits(
                currentStreak = streak,
                weekdays = weekdays.toList(),
                averageMs = if (active == 0) 0L else total / active,
                recent = List(RECENT_DAYS) { idx ->
                    val back = RECENT_DAYS - 1 - idx
                    msOn(today.minusDays(back.toLong()))
                },
                months = months.toList(),
            )
        }
    }
}

@Immutable
data class ProfileTrackStat(
    val trackKey: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val ms: Long,
    val plays: Int,
)

@Immutable
data class ProfileArtistStat(
    val name: String,
    val artworkUrl: String? = null,
    val artistId: String? = null,
    val ms: Long,
    val plays: Int,
)

@Immutable
data class ProfileAlbumStat(
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val albumId: String? = null,
    val ms: Long,
    val plays: Int,
)

@Immutable
data class ProfileReplayDay(
    val track: ProfileTrackStat,
    val day: LocalDate,
    val plays: Int,
) {
    companion object {
        const val MINIMUM_REPLAYS = 3
    }
}

@Immutable
data class ProfileAllTime(
    val totalMs: Long = 0L,
    val distinctSongs: Int = 0,
    val distinctArtists: Int = 0,
    val distinctAlbums: Int = 0,
    val activeDays: Int = 0,
    val longestStreak: Int = 0,
    val favoriteWeekday: Int? = null,
    val peakDay: LocalDate? = null,
    val peakDayMs: Long = 0L,
    val since: LocalDate? = null,
    val topArtists: List<ProfileArtistStat> = emptyList(),
    val topAlbums: List<ProfileAlbumStat> = emptyList(),
    val topTracks: List<ProfileTrackStat> = emptyList(),
    val replay: ProfileReplayDay? = null,
) {
    val isEmpty: Boolean
        get() = totalMs <= 0L || topTracks.isEmpty()
}

@Immutable
data class ProfileMonthWindow(
    val totalMs: Long = 0L,
    val previousMs: Long = 0L,
    val changePercent: Int? = null,
    val newArtists: List<String> = emptyList(),
    val distinctSongs: Int = 0,
)

@Immutable
data class ProfileCollection(
    val songCount: Int = 0,
    val albumCount: Int = 0,
    val genreCount: Int = 0,
    val likedCount: Int = 0,
    val playlistCount: Int = 0,
    val artistCount: Int = 0,
)

enum class ProfileTrait {
    ON_A_STREAK,
    DAILY_RITUAL,
    MARATHON,
    ON_THE_RISE,
    AUDIOPHILE,
    LOSSLESS_PURIST,
    NIGHT_OWL,
    EARLY_BIRD,
    DAYTIME,
    SUNSET,
    WEEKENDER,
    WORKDAY,
    LOYAL,
    DEVOTEE,
    EXPLORER,
    SONG_HUNTER,
    ECLECTIC,
    THROWBACK,
    FRESH_EARS,
    ON_REPEAT,
    PATIENT,
    QUICK_SKIPPER,
}

@Immutable
data class ProfileTraitFact(
    val trait: ProfileTrait,
    val share: Double = 0.0,
    val count: Int = 0,
    val subject: String = "",
)

@Immutable
data class ProfileOverview(
    val allTime: ProfileAllTime = ProfileAllTime(),
    val month: ProfileMonthWindow = ProfileMonthWindow(),
    val genres: List<ProfileGenre> = emptyList(),
    val genreMs: Long = 0L,
    val habits: ProfileHabits = ProfileHabits(),
    val sound: ProfileSound = ProfileSound(),
    val since: LocalDate? = null,
    val collection: ProfileCollection = ProfileCollection(),
) {
    val hasListening: Boolean get() = !allTime.isEmpty
}

/** Indexed metadata attached to a track for decade, genre, format, and artwork attribution. */
data class TrackMeta(
    val year: Int? = null,
    val genre: String? = null,
    val codecName: String? = null,
    val mimeType: String? = null,
    val localPath: String? = null,
    val bitDepth: Int? = null,
    val sampleRateHz: Int? = null,
    val artworkUrl: String? = null,
)

private val KNOWN_LOSSY = setOf("aac", "eac3", "ac3", "ac4", "mp3", "opus", "vorbis", "ogg", "wma")
private val KNOWN_LOSSLESS = setOf("flac", "alac", "wav", "aiff", "dsd", "pcm")
private val UNIT_SEP = Char(31).toString()
private val GENRE_SPLIT_REGEX = Regex("[,;/]")
private val WHITESPACE_REGEX = Regex("\\s+")

private const val PROFILE_GENRE_SONG_LIMIT = 800
private const val ONE_HOUR_MS = 3_600_000L

fun normalizeLookupText(text: String): String =
    text.trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, " ")

fun profileMatchKey(title: String, artist: String): String {
    val cleanTitle = normalizeLookupText(title)
    if (cleanTitle.isEmpty()) return ""
    return cleanTitle + UNIT_SEP + normalizeLookupText(artist)
}

fun splitGenreNames(tag: String?): List<String> {
    if (tag.isNullOrBlank()) return emptyList()
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<String>()
    for (part in tag.split(GENRE_SPLIT_REGEX)) {
        val clean = part.trim()
        if (clean.isEmpty()) continue
        val key = clean.lowercase(Locale.ROOT)
        if (seen.add(key)) result.add(clean)
    }
    return result
}

fun normalizeAudioFormat(
    codecName: String? = null,
    mimeType: String? = null,
    localPath: String? = null,
): String? {
    val codec = codecName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
    if (codec != null) {
        return when {
            codec == "alac" -> "alac"
            codec == "flac" -> "flac"
            codec == "opus" -> "opus"
            codec == "vorbis" -> "vorbis"
            codec == "eac3" || codec == "ec-3" || codec == "e-ac-3" -> "eac3"
            codec == "ac3" || codec == "ac-3" -> "ac3"
            codec == "ac4" || codec == "ac-4" -> "ac4"
            codec.contains("mp3") || codec == "mpeg" -> "mp3"
            codec.contains("aac") || codec.startsWith("mp4a") -> "aac"
            codec.startsWith("dsd") || codec == "dsf" || codec == "dff" -> "dsd"
            codec.startsWith("pcm") || codec == "wav" -> "wav"
            codec.contains("aiff") -> "aiff"
            codec.contains("wma") -> "wma"
            else -> codec
        }
    }

    val mime = mimeType?.trim()?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()
    val fromMime = when (mime) {
        "audio/flac", "audio/x-flac" -> "flac"
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/aac", "audio/aacp", "audio/adts" -> "aac"
        "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
        "audio/opus" -> "opus"
        "audio/ogg", "application/ogg" -> "ogg"
        "audio/vorbis" -> "vorbis"
        "audio/wav", "audio/x-wav", "audio/vnd.wave" -> "wav"
        "audio/aiff", "audio/x-aiff" -> "aiff"
        "audio/dsf", "audio/x-dsf", "audio/dsd", "audio/x-dsd", "audio/dff" -> "dsd"
        "audio/eac3" -> "eac3"
        "audio/ac3" -> "ac3"
        "audio/ac4" -> "ac4"
        "audio/alac" -> "alac"
        "audio/x-ms-wma" -> "wma"
        else -> null
    }
    if (fromMime != null) return fromMime

    val ext = localPath?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
    return when (ext) {
        "flac", "alac", "mp3", "aac", "m4a", "opus", "ogg", "wav", "aiff", "wma" -> ext
        "aif" -> "aiff"
        "dsf", "dff" -> "dsd"
        else -> null
    }
}

fun profileQualityOf(
    codecName: String? = null,
    mimeType: String? = null,
    localPath: String? = null,
    bitDepth: Int? = null,
    sampleRateHz: Int? = null,
): ProfileQuality? {
    val format = normalizeAudioFormat(codecName = codecName, mimeType = mimeType, localPath = localPath)
        ?: return null
    if (format in KNOWN_LOSSY) return ProfileQuality.LOSSY
    val depth = bitDepth ?: 0
    if (depth > 0 || format in KNOWN_LOSSLESS) {
        return if (depth > 16 || (sampleRateHz ?: 0) > 48_000 || format == "dsd") {
            ProfileQuality.HI_RES
        } else {
            ProfileQuality.LOSSLESS
        }
    }
    // MP4/M4A without explicit ALAC codec or bit depth holds AAC.
    return if (format == "m4a") ProfileQuality.LOSSY else null
}

fun displayFormatName(normalized: String): String = when (normalized) {
    "opus" -> "Opus"
    "vorbis" -> "Vorbis"
    "m4a", "aac" -> "AAC"
    "eac3" -> "E-AC-3"
    "ac3" -> "AC-3"
    "ac4" -> "AC-4"
    "dsd" -> "DSD"
    "ogg" -> "Ogg"
    else -> normalized.uppercase(Locale.ROOT)
}

/** How few of [artists] (sorted most heard first) make up half of total artist listening time. */
fun profileArtistsForHalf(artists: List<ProfileArtistStat>): Int {
    val total = artists.sumOf { it.ms }
    if (total <= 0L) return 0
    var cumulative = 0L
    artists.forEachIndexed { index, artist ->
        cumulative += artist.ms
        if (cumulative * 2L >= total) return index + 1
    }
    return artists.size
}

/** One-line readable taste summary ("Mostly Rock", "Mostly Rock with Pop, Indie", etc.). */
fun tasteSummaryText(genres: List<ProfileGenre>, totalGenreMs: Long): String? {
    if (genres.isEmpty() || totalGenreMs <= 0L) return null
    val top = genres.first()
    val share = top.ms.toDouble() / totalGenreMs.toDouble()
    return when {
        share >= 0.65 || genres.size == 1 -> "Mostly ${top.name}"
        share >= 0.40 -> {
            val rest = genres.drop(1).take(2).joinToString(", ") { it.name }
            "Mostly ${top.name} with $rest"
        }
        else -> {
            val mix = genres.take(3).joinToString(", ") { it.name }
            "A mix of $mix"
        }
    }
}

fun computeProfileOverview(
    buckets: List<StoredBucket>,
    metadataByTrackKey: Map<String, TrackMeta> = emptyMap(),
    metadataByMatchKey: Map<String, TrackMeta> = emptyMap(),
    albumArtByKey: Map<String, String> = emptyMap(),
    artistArtByKey: Map<String, String> = emptyMap(),
    collection: ProfileCollection = ProfileCollection(),
    today: LocalDate = LocalDate.now(),
): ProfileOverview {
    if (buckets.isEmpty()) {
        return ProfileOverview(collection = collection)
    }

    val tracks = LinkedHashMap<String, TrackEntry>()
    val artists = LinkedHashMap<String, NameEntry>()
    val albums = LinkedHashMap<String, NameEntry>()
    val dailyTotals = LinkedHashMap<LocalDate, Long>()

    for (bucket in buckets) {
        val ym = runCatching { YearMonth.parse(bucket.month) }.getOrNull()
        for (entry in bucket.tracks) {
            val key = ListeningStats.mergeKey(entry)
            tracks.merge(key, entry.copy(days = entry.days.mapValuesTo(mutableMapOf()) { it.value.copy() })) { existing, incoming ->
                existing.also { it.absorb(incoming) }
            }
        }
        for (entry in bucket.artists) {
            val lead = ListeningStats.primaryArtist(entry.name) ?: entry.name
            val copy = entry.copy(
                name = lead,
                days = entry.days.mapValuesTo(mutableMapOf()) { it.value.copy() },
            )
            artists.merge(lead.lowercase(Locale.ROOT), copy) { existing, incoming ->
                existing.also { it.absorb(incoming) }
            }
        }
        for (entry in bucket.albums) {
            val key = entry.id ?: (entry.name.lowercase(Locale.ROOT) + UNIT_SEP + entry.sub.orEmpty().lowercase(Locale.ROOT))
            val copy = entry.copy(days = entry.days.mapValuesTo(mutableMapOf()) { it.value.copy() })
            albums.merge(key, copy) { existing, incoming ->
                existing.also { it.absorb(incoming) }
            }
        }
        if (ym != null) {
            for ((dayOfMonth, ms) in bucket.days) {
                if (ms <= 0L || dayOfMonth !in 1..ym.lengthOfMonth()) continue
                val date = ym.atDay(dayOfMonth)
                dailyTotals[date] = (dailyTotals[date] ?: 0L) + ms
            }
        }
    }

    fun resolveMeta(track: TrackEntry): TrackMeta? =
        metadataByTrackKey[track.id] ?: metadataByMatchKey[profileMatchKey(track.title, track.artist)]

    // Fallback: collect track covers per album/artist so historical entries gain art.
    val trackArtByArtist = HashMap<String, String>()
    val trackArtByAlbum = HashMap<String, String>()
    val sortedTrackEntries = tracks.values.sortedWith(
        compareByDescending<TrackEntry> { it.ms }.thenByDescending { it.plays },
    )
    for (entry in sortedTrackEntries) {
        val art = entry.art ?: resolveMeta(entry)?.artworkUrl ?: continue
        val lead = ListeningStats.primaryArtist(entry.artist)?.lowercase(Locale.ROOT)
        if (lead != null && !trackArtByArtist.containsKey(lead)) trackArtByArtist[lead] = art
        val alb = entry.album?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (alb != null && !trackArtByAlbum.containsKey(alb)) trackArtByAlbum[alb] = art
    }

    val topTracks = sortedTrackEntries.map { entry ->
        val art = entry.art ?: resolveMeta(entry)?.artworkUrl
        ProfileTrackStat(
            trackKey = entry.id,
            title = entry.title,
            artist = entry.artist,
            album = entry.album,
            artworkUrl = art,
            artistId = entry.artistId,
            albumId = entry.albumId,
            ms = entry.ms,
            plays = entry.plays,
        )
    }

    val topArtists = artists.values
        .filter { it.ms > 0L }
        .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
        .map { entry ->
            val key = entry.name.lowercase(Locale.ROOT)
            val art = entry.art ?: artistArtByKey[key] ?: trackArtByArtist[key]
            ProfileArtistStat(
                name = entry.name,
                artworkUrl = art,
                artistId = entry.id,
                ms = entry.ms,
                plays = entry.plays,
            )
        }

    val foldedAlbums = ListeningStats.foldAlbumsByTitle(albums.values)
    val topAlbums = foldedAlbums
        .filter { it.ms > 0L }
        .sortedWith(compareByDescending<NameEntry> { it.ms }.thenByDescending { it.plays })
        .map { entry ->
            val key = entry.name.trim().lowercase(Locale.ROOT)
            val art = entry.art ?: albumArtByKey[key] ?: trackArtByAlbum[key]
            ProfileAlbumStat(
                title = entry.name,
                artist = entry.sub.orEmpty(),
                artworkUrl = art,
                albumId = entry.id,
                ms = entry.ms,
                plays = entry.plays,
            )
        }

    val totalMsFromDays = dailyTotals.values.sum()
    val totalMs = if (totalMsFromDays > 0L) totalMsFromDays else sortedTrackEntries.sumOf { it.ms }

    val orderedDays = dailyTotals.entries.filter { it.value > 0L }.map { it.key }.sorted()
    val since = orderedDays.firstOrNull()
    var peakDay: LocalDate? = null
    var peakDayMs = 0L
    val weekdayTotals = LongArray(7)
    var longestStreak = 0
    var streak = 0
    var previousDay: LocalDate? = null
    for (day in orderedDays) {
        val ms = dailyTotals.getValue(day)
        if (ms > peakDayMs) {
            peakDayMs = ms
            peakDay = day
        }
        weekdayTotals[day.dayOfWeek.value - 1] += ms
        streak = if (previousDay != null && previousDay.plusDays(1) == day) streak + 1 else 1
        if (streak > longestStreak) longestStreak = streak
        previousDay = day
    }
    var favoriteWeekday: Int? = null
    var favoriteWeekdayMs = 0L
    weekdayTotals.forEachIndexed { idx, ms ->
        if (ms > favoriteWeekdayMs) {
            favoriteWeekdayMs = ms
            favoriteWeekday = idx + 1
        }
    }

    // Most replayed single track in a single calendar day.
    var bestReplay: ProfileReplayDay? = null
    var bestReplayMs = 0L
    for (i in sortedTrackEntries.indices) {
        val entry = sortedTrackEntries[i]
        val trackStat = topTracks[i]
        for ((dayStr, stats) in entry.days) {
            if (stats.plays < ProfileReplayDay.MINIMUM_REPLAYS) continue
            val day = runCatching { LocalDate.parse(dayStr) }.getOrNull() ?: continue
            val current = bestReplay
            val isBetter = current == null ||
                stats.plays > current.plays ||
                (stats.plays == current.plays && (stats.ms > bestReplayMs || (stats.ms == bestReplayMs && day.isAfter(current.day))))
            if (isBetter) {
                bestReplay = ProfileReplayDay(track = trackStat, day = day, plays = stats.plays)
                bestReplayMs = stats.ms
            }
        }
    }

    val allTime = ProfileAllTime(
        totalMs = totalMs,
        distinctSongs = topTracks.size,
        distinctArtists = topArtists.size,
        distinctAlbums = topAlbums.size,
        activeDays = orderedDays.size,
        longestStreak = longestStreak,
        favoriteWeekday = favoriteWeekday,
        peakDay = peakDay,
        peakDayMs = peakDayMs,
        since = since,
        topArtists = topArtists,
        topAlbums = topAlbums,
        topTracks = topTracks,
        replay = bestReplay,
    )

    // Last 30 days [today - 29 .. today] vs previous 30 days [today - 59 .. today - 30].
    val monthStart = today.minusDays((ProfileHabits.RECENT_DAYS - 1).toLong())
    val prevStart = monthStart.minusDays(ProfileHabits.RECENT_DAYS.toLong())
    var recentMs = 0L
    var previousMs = 0L
    for ((day, ms) in dailyTotals) {
        when {
            !day.isBefore(monthStart) && !day.isAfter(today) -> recentMs += ms
            !day.isBefore(prevStart) && day.isBefore(monthStart) -> previousMs += ms
        }
    }
    val changePercent = if (previousMs <= 0L) {
        null
    } else {
        (((recentMs - previousMs).toDouble() * 100.0) / previousMs.toDouble()).roundToInt()
    }

    val hasEarlierDays = orderedDays.any { it.isBefore(monthStart) }
    val newArtists = if (!hasEarlierDays) {
        emptyList()
    } else {
        artists.values.mapNotNull { artist ->
            var recentArtistMs = 0L
            var heardEarlier = false
            for ((dayStr, stats) in artist.days) {
                if (stats.ms <= 0L && stats.plays <= 0) continue
                val date = runCatching { LocalDate.parse(dayStr) }.getOrNull() ?: continue
                if (date.isBefore(monthStart)) {
                    heardEarlier = true
                    break
                } else if (!date.isAfter(today)) {
                    recentArtistMs += stats.ms
                }
            }
            if (!heardEarlier && recentArtistMs > 0L) artist.name to recentArtistMs else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    var distinctSongs30d = 0
    for (entry in sortedTrackEntries) {
        val playedInWindow = entry.days.entries.any { (dayStr, stats) ->
            if (stats.ms <= 0L && stats.plays <= 0) return@any false
            val date = runCatching { LocalDate.parse(dayStr) }.getOrNull() ?: return@any false
            !date.isBefore(monthStart) && !date.isAfter(today)
        }
        if (playedInWindow) distinctSongs30d++
    }

    val monthWindow = ProfileMonthWindow(
        totalMs = recentMs,
        previousMs = previousMs,
        changePercent = changePercent,
        newArtists = newArtists,
        distinctSongs = distinctSongs30d,
    )

    val habits = ProfileHabits.of(dailyTotals, today)
    val heard = topTracks.take(PROFILE_GENRE_SONG_LIMIT)
    val genresResult = computeGenres(heard, metadataByTrackKey, metadataByMatchKey)
    val sound = computeSound(heard, metadataByTrackKey, metadataByMatchKey, today)

    return ProfileOverview(
        allTime = allTime,
        month = monthWindow,
        genres = genresResult.first,
        genreMs = genresResult.second,
        habits = habits,
        sound = sound,
        since = since,
        collection = collection,
    )
}

private fun computeGenres(
    tracks: List<ProfileTrackStat>,
    byTrackKey: Map<String, TrackMeta>,
    byMatchKey: Map<String, TrackMeta>,
): Pair<List<ProfileGenre>, Long> {
    val totals = LinkedHashMap<String, Long>()
    val spellings = LinkedHashMap<String, LinkedHashMap<String, Long>>()
    var knownMs = 0L

    for (track in tracks) {
        val meta = byTrackKey[track.trackKey] ?: byMatchKey[profileMatchKey(track.title, track.artist)] ?: continue
        val names = splitGenreNames(meta.genre)
        if (names.isEmpty()) continue
        knownMs += track.ms
        for (name in names) {
            val key = normalizeLookupText(name)
            totals[key] = (totals[key] ?: 0L) + track.ms
            val variants = spellings.getOrPut(key) { LinkedHashMap() }
            variants[name] = (variants[name] ?: 0L) + track.ms
        }
    }

    val list = totals.entries.map { (key, ms) ->
        val bestSpelling = spellings.getValue(key).entries.maxWith { a, b ->
            val byMs = a.value.compareTo(b.value)
            if (byMs != 0) byMs else b.key.compareTo(a.key)
        }.key
        ProfileGenre(name = bestSpelling, ms = ms)
    }.sortedWith(compareByDescending<ProfileGenre> { it.ms }.thenBy { it.name })

    return list to knownMs
}

private fun computeSound(
    tracks: List<ProfileTrackStat>,
    byTrackKey: Map<String, TrackMeta>,
    byMatchKey: Map<String, TrackMeta>,
    today: LocalDate,
): ProfileSound {
    val latestYear = today.year + 1
    val recentFrom = today.year - 1
    val decades = HashMap<Int, Long>()
    val qualityTotals = HashMap<ProfileQuality, Long>()
    val formatTotals = HashMap<String, Long>()
    var datedMs = 0L
    var recentMs = 0L
    var qualityMs = 0L

    for (track in tracks) {
        val meta = byTrackKey[track.trackKey] ?: byMatchKey[profileMatchKey(track.title, track.artist)] ?: continue
        val year = meta.year
        if (year != null && year in 1900..latestYear) {
            val decade = year - (year % 10)
            decades[decade] = (decades[decade] ?: 0L) + track.ms
            datedMs += track.ms
            if (year >= recentFrom) recentMs += track.ms
        }
        val tier = profileQualityOf(
            codecName = meta.codecName,
            mimeType = meta.mimeType,
            localPath = meta.localPath,
            bitDepth = meta.bitDepth,
            sampleRateHz = meta.sampleRateHz,
        )
        if (tier != null) {
            qualityTotals[tier] = (qualityTotals[tier] ?: 0L) + track.ms
            qualityMs += track.ms
            val fmt = normalizeAudioFormat(meta.codecName, meta.mimeType, meta.localPath)
            if (fmt != null) {
                val label = displayFormatName(fmt)
                formatTotals[label] = (formatTotals[label] ?: 0L) + track.ms
            }
        }
    }

    return ProfileSound(
        decades = decades.entries.sortedBy { it.key }.map { ProfileDecade(it.key, it.value) },
        decadeMs = datedMs,
        quality = qualityTotals,
        qualityMs = qualityMs,
        formats = formatTotals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .map { ProfileFormat(it.key, it.value) },
        recentMs = recentMs,
    )
}

/** Ranks all 22 Mornye traits cleanly with linear 1..2 normalization above threshold, breaking ties by enum order. */
fun computeProfileTraits(
    overview: ProfileOverview,
    rhythm: ProfileRhythm? = null,
    limit: Int = 5,
    today: LocalDate = LocalDate.now(),
): List<ProfileTraitFact> {
    if (limit <= 0) return emptyList()
    val found = mutableListOf<Pair<ProfileTraitFact, Double>>()

    fun consider(
        trait: ProfileTrait,
        value: Double,
        threshold: Double,
        full: Double,
        share: Double = 0.0,
        count: Int = 0,
        subject: String = "",
    ) {
        if (value < threshold || full <= threshold) return
        val normalized = ((value - threshold) / (full - threshold)).coerceIn(0.0, 1.0)
        found.add(
            ProfileTraitFact(
                trait = trait,
                share = share,
                count = count,
                subject = subject,
            ) to (1.0 + normalized),
        )
    }

    val habits = overview.habits
    val all = overview.allTime

    consider(
        trait = ProfileTrait.ON_A_STREAK,
        value = habits.currentStreak.toDouble(),
        threshold = 7.0,
        full = 30.0,
        count = habits.currentStreak,
    )

    val since = overview.since
    if (since != null) {
        val span = (ChronoUnit.DAYS.between(since, today) + 1L).toInt()
        if (span >= 30) {
            val daily = min(all.activeDays.toDouble() / span.toDouble(), 1.0)
            consider(
                trait = ProfileTrait.DAILY_RITUAL,
                value = daily,
                threshold = 0.80,
                full = 1.0,
                share = daily,
            )
        }
    }

    consider(
        trait = ProfileTrait.MARATHON,
        value = all.peakDayMs.toDouble(),
        threshold = (5L * ONE_HOUR_MS).toDouble(),
        full = (12L * ONE_HOUR_MS).toDouble(),
        count = (all.peakDayMs / 60_000L).toInt(),
    )

    val change = overview.month.changePercent
    if (change != null && overview.month.totalMs >= 2L * ONE_HOUR_MS) {
        consider(
            trait = ProfileTrait.ON_THE_RISE,
            value = change.toDouble(),
            threshold = 50.0,
            full = 200.0,
            share = change / 100.0,
        )
    }

    val sound = overview.sound
    if (sound.qualityMs >= ONE_HOUR_MS) {
        val hiRes = sound.share(ProfileQuality.HI_RES)
        val lossless = hiRes + sound.share(ProfileQuality.LOSSLESS)
        if (hiRes >= 0.50) {
            consider(
                trait = ProfileTrait.AUDIOPHILE,
                value = hiRes,
                threshold = 0.50,
                full = 1.0,
                share = hiRes,
            )
        } else {
            consider(
                trait = ProfileTrait.LOSSLESS_PURIST,
                value = lossless,
                threshold = 0.95,
                full = 1.0,
                share = lossless,
            )
        }
    }

    if (rhythm != null && !rhythm.isEmpty && rhythm.playedThrough > 0) {
        val busiest = rhythm.dominantDaypart
        if (busiest != null) {
            val share = (rhythm.dayparts[busiest] ?: 0).toDouble() / rhythm.playedThrough.toDouble()
            val (trait, threshold) = when (busiest) {
                ProfileDaypart.NIGHT -> ProfileTrait.NIGHT_OWL to 0.35
                ProfileDaypart.MORNING -> ProfileTrait.EARLY_BIRD to 0.35
                ProfileDaypart.AFTERNOON -> ProfileTrait.DAYTIME to 0.45
                ProfileDaypart.EVENING -> ProfileTrait.SUNSET to 0.45
            }
            consider(trait = trait, value = share, threshold = threshold, full = 0.80, share = share)
        }
        val through = rhythm.throughShare
        consider(
            trait = ProfileTrait.PATIENT,
            value = through,
            threshold = 0.90,
            full = 1.0,
            share = through,
        )
        consider(
            trait = ProfileTrait.QUICK_SKIPPER,
            value = 1.0 - through,
            threshold = 0.40,
            full = 0.80,
            share = 1.0 - through,
        )
    }

    val weekMs = habits.weekdays.sum()
    if (weekMs >= 2L * ONE_HOUR_MS) {
        val weekendShare = (habits.weekdays[5] + habits.weekdays[6]).toDouble() / weekMs.toDouble()
        consider(
            trait = ProfileTrait.WEEKENDER,
            value = weekendShare,
            threshold = 0.45,
            full = 0.80,
            share = weekendShare,
        )
        consider(
            trait = ProfileTrait.WORKDAY,
            value = 1.0 - weekendShare,
            threshold = 0.88,
            full = 1.0,
            share = 1.0 - weekendShare,
        )
    }

    val artists = all.topArtists
    val artistTotalMs = artists.sumOf { it.ms }
    if (artists.size >= 3 && artistTotalMs > 0L) {
        val share = artists.first().ms.toDouble() / artistTotalMs.toDouble()
        consider(
            trait = ProfileTrait.LOYAL,
            value = share,
            threshold = 0.25,
            full = 0.70,
            share = share,
            subject = artists.first().name,
        )
    }

    val genres = overview.genres
    if (genres.isNotEmpty() && overview.genreMs > 0L) {
        val topShare = genres.first().ms.toDouble() / overview.genreMs.toDouble()
        consider(
            trait = ProfileTrait.DEVOTEE,
            value = topShare,
            threshold = 0.60,
            full = 1.0,
            share = topShare,
            subject = genres.first().name,
        )
        if (topShare < 0.30) {
            consider(
                trait = ProfileTrait.ECLECTIC,
                value = genres.size.toDouble(),
                threshold = 8.0,
                full = 24.0,
                share = topShare,
                count = genres.size,
            )
        }
    }

    val newArtistCount = overview.month.newArtists.size
    consider(
        trait = ProfileTrait.EXPLORER,
        value = newArtistCount.toDouble(),
        threshold = 10.0,
        full = 50.0,
        count = newArtistCount,
    )

    val monthSongs = overview.month.distinctSongs
    consider(
        trait = ProfileTrait.SONG_HUNTER,
        value = monthSongs.toDouble(),
        threshold = 200.0,
        full = 800.0,
        count = monthSongs,
    )

    if (sound.decadeMs >= ONE_HOUR_MS) {
        val old = sound.before(2000)
        val fresh = sound.recentMs.toDouble() / sound.decadeMs.toDouble()
        consider(trait = ProfileTrait.THROWBACK, value = old, threshold = 0.40, full = 0.90, share = old)
        consider(trait = ProfileTrait.FRESH_EARS, value = fresh, threshold = 0.40, full = 0.90, share = fresh)
    }

    val replay = all.replay
    if (replay != null) {
        consider(
            trait = ProfileTrait.ON_REPEAT,
            value = replay.plays.toDouble(),
            threshold = 8.0,
            full = 40.0,
            count = replay.plays,
            subject = replay.track.title,
        )
    }

    return found.sortedWith(
        compareByDescending<Pair<ProfileTraitFact, Double>> { it.second }
            .thenBy { it.first.trait.ordinal },
    ).take(limit).map { it.first }
}

/** Picks highest-quality metadata row per track & normalized title+artist key. */
internal fun mergeTrackMetaLookup(
    entries: Iterable<Pair<String, TrackMeta>>,
    matchEntries: Iterable<Pair<String, TrackMeta>>,
): Pair<Map<String, TrackMeta>, Map<String, TrackMeta>> {
    val byTrack = HashMap<String, TrackMeta>()
    val byMatch = HashMap<String, TrackMeta>()

    fun absorb(target: MutableMap<String, TrackMeta>, key: String, candidate: TrackMeta) {
        if (key.isEmpty()) return
        val existing = target[key]
        if (existing == null) {
            target[key] = candidate
            return
        }
        val oldTier = profileQualityOf(existing.codecName, existing.mimeType, existing.localPath, existing.bitDepth, existing.sampleRateHz)
        val newTier = profileQualityOf(candidate.codecName, candidate.mimeType, candidate.localPath, candidate.bitDepth, candidate.sampleRateHz)
        val preferNewQuality = newTier != null && (oldTier == null || newTier.ordinal < oldTier.ordinal)
        target[key] = TrackMeta(
            year = existing.year ?: candidate.year,
            genre = existing.genre?.takeIf { it.isNotBlank() } ?: candidate.genre,
            codecName = if (preferNewQuality) candidate.codecName else existing.codecName ?: candidate.codecName,
            mimeType = if (preferNewQuality) candidate.mimeType else existing.mimeType ?: candidate.mimeType,
            localPath = if (preferNewQuality) candidate.localPath else existing.localPath ?: candidate.localPath,
            bitDepth = if (preferNewQuality) candidate.bitDepth else existing.bitDepth ?: candidate.bitDepth,
            sampleRateHz = if (preferNewQuality) candidate.sampleRateHz else existing.sampleRateHz ?: candidate.sampleRateHz,
            artworkUrl = existing.artworkUrl ?: candidate.artworkUrl,
        )
    }

    entries.forEach { (k, v) -> absorb(byTrack, k, v) }
    matchEntries.forEach { (k, v) -> absorb(byMatch, k, v) }
    return byTrack to byMatch
}

fun formatUtcEpochMonthYear(ms: Long): Pair<Int, Int> {
    val dt = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return dt.year to dt.monthValue
}
