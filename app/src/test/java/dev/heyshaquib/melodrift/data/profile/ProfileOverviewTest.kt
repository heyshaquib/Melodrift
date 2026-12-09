package dev.heyshaquib.melodrift.data.profile

import dev.heyshaquib.melodrift.data.stats.DayStats
import dev.heyshaquib.melodrift.data.stats.NameEntry
import dev.heyshaquib.melodrift.data.stats.RhythmEntry
import dev.heyshaquib.melodrift.data.stats.RhythmKind
import dev.heyshaquib.melodrift.data.stats.StoredBucket
import dev.heyshaquib.melodrift.data.stats.TrackEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProfileOverviewTest {

    @Test
    fun profileHabits_keepsYesterdayStreakAlive_andComputesWindows() {
        val today = LocalDate.of(2026, 12, 9)
        val days = mapOf(
            today.minusDays(1) to 1_800_000L,
            today.minusDays(2) to 1_200_000L,
            today.minusDays(3) to 900_000L,
            today.minusMonths(2) to 600_000L,
        )

        val habits = ProfileHabits.of(days, today)
        assertEquals(3, habits.currentStreak)
        assertEquals(30, habits.recent.size)
        assertEquals(0L, habits.recent.last())
        assertEquals(1_800_000L, habits.recent[habits.recent.size - 2])
        assertEquals(12, habits.months.size)
        assertEquals(600_000L, habits.months[habits.months.size - 3])
    }

    @Test
    fun profileDaypart_and_rhythm_requireThresholdAndPickDominantHourBand() {
        assertEquals(ProfileDaypart.MORNING, ProfileDaypart.of(5))
        assertEquals(ProfileDaypart.AFTERNOON, ProfileDaypart.of(12))
        assertEquals(ProfileDaypart.EVENING, ProfileDaypart.of(18))
        assertEquals(ProfileDaypart.NIGHT, ProfileDaypart.of(23))
        assertEquals(ProfileDaypart.NIGHT, ProfileDaypart.of(2))

        val small = ProfileRhythm.of(
            List(19) { RhythmEntry(atMs = it * 1_000L, hour = 23, kind = RhythmKind.PLAYED_THROUGH) },
        )
        assertTrue(small.isEmpty)

        val entries = buildList {
            repeat(18) { add(RhythmEntry(atMs = it * 1_000L, hour = 23, kind = RhythmKind.PLAYED_THROUGH)) }
            repeat(2) { add(RhythmEntry(atMs = 100_000L + it, hour = 9, kind = RhythmKind.SKIPPED)) }
        }
        val full = ProfileRhythm.of(entries)
        assertFalse(full.isEmpty)
        assertEquals(18, full.playedThrough)
        assertEquals(2, full.skipped)
        assertEquals(0.9, full.throughShare, 1e-6)
        assertEquals(ProfileDaypart.NIGHT, full.dominantDaypart)
    }

    @Test
    fun qualityAndFormatAndGenreHelpers_classifyCorrectly() {
        assertEquals(
            ProfileQuality.HI_RES,
            profileQualityOf(codecName = "flac", bitDepth = 24, sampleRateHz = 96_000),
        )
        assertEquals(
            ProfileQuality.HI_RES,
            profileQualityOf(localPath = "/music/track.dsf"),
        )
        assertEquals(
            ProfileQuality.LOSSLESS,
            profileQualityOf(codecName = "alac", bitDepth = 16, sampleRateHz = 44_100),
        )
        assertEquals(
            ProfileQuality.LOSSY,
            profileQualityOf(mimeType = "audio/mp4", localPath = "/music/song.m4a"),
        )
        assertEquals(
            ProfileQuality.LOSSY,
            profileQualityOf(codecName = "opus"),
        )

        assertEquals(listOf("Alt Rock", "Electronic", "Indie"), splitGenreNames("Alt Rock, Electronic / Indie"))
        assertEquals(listOf("Rock"), splitGenreNames("Rock; rock"))
    }

    @Test
    fun profileArtistsForHalf_countsMinimalHeadCoveringHalf() {
        val list = listOf(
            ProfileArtistStat(name = "A", ms = 50L, plays = 1),
            ProfileArtistStat(name = "B", ms = 30L, plays = 1),
            ProfileArtistStat(name = "C", ms = 20L, plays = 1),
        )
        assertEquals(1, profileArtistsForHalf(list))

        val spread = listOf(
            ProfileArtistStat(name = "A", ms = 40L, plays = 1),
            ProfileArtistStat(name = "B", ms = 35L, plays = 1),
            ProfileArtistStat(name = "C", ms = 25L, plays = 1),
        )
        assertEquals(2, profileArtistsForHalf(spread))
    }

    @Test
    fun computeProfileOverview_emptyPreservesCollection_andComputesStatsWithPriorNewArtistGate() {
        val collection = ProfileCollection(
            songCount = 120,
            albumCount = 14,
            genreCount = 6,
            likedCount = 25,
            playlistCount = 3,
            artistCount = 19,
        )
        val empty = computeProfileOverview(buckets = emptyList(), collection = collection)
        assertFalse(empty.hasListening)
        assertEquals(collection, empty.collection)

        val today = LocalDate.of(2026, 12, 9)
        val novDay = "2026-11-05"
        val decDay = "2026-12-08"

        val oldTrack = TrackEntry(
            id = "t1",
            title = "Echo",
            artist = "Veteran",
            album = "Origins",
            ms = 3_600_000L,
            plays = 10,
            days = mutableMapOf(novDay to DayStats(3_600_000L, 10)),
        )
        val newTrack = TrackEntry(
            id = "t2",
            title = "Neon",
            artist = "Newcomer",
            album = "Night",
            ms = 7_200_000L,
            plays = 20,
            days = mutableMapOf(decDay to DayStats(7_200_000L, 20)),
        )

        val buckets = listOf(
            StoredBucket(
                month = "2026-11",
                tracks = listOf(oldTrack),
                artists = listOf(
                    NameEntry(
                        name = "Veteran",
                        ms = 3_600_000L,
                        plays = 10,
                        days = mutableMapOf(novDay to DayStats(3_600_000L, 10)),
                    ),
                ),
                days = mapOf(5 to 3_600_000L),
            ),
            StoredBucket(
                month = "2026-12",
                tracks = listOf(newTrack),
                artists = listOf(
                    NameEntry(
                        name = "Newcomer",
                        ms = 7_200_000L,
                        plays = 20,
                        days = mutableMapOf(decDay to DayStats(7_200_000L, 20)),
                    ),
                ),
                days = mapOf(8 to 7_200_000L),
            ),
        )

        val meta = mapOf(
            "t1" to TrackMeta(year = 1994, genre = "Rock", codecName = "flac", bitDepth = 24, sampleRateHz = 96_000),
            "t2" to TrackMeta(year = 2025, genre = "Electronic", codecName = "flac", bitDepth = 24, sampleRateHz = 96_000),
        )

        val overview = computeProfileOverview(
            buckets = buckets,
            metadataByTrackKey = meta,
            collection = collection,
            today = today,
        )

        assertTrue(overview.hasListening)
        assertEquals(10_800_000L, overview.allTime.totalMs)
        assertEquals(listOf("Newcomer"), overview.month.newArtists)
        assertEquals(1, overview.month.distinctSongs)
        assertEquals(ProfileQuality.HI_RES to 10_800_000L, overview.sound.quality.entries.single().toPair())
        assertEquals(ProfileTrait.AUDIOPHILE, computeProfileTraits(overview = overview, limit = 5, today = today).firstOrNull()?.trait)
    }

    @Test
    fun computeProfileOverview_withoutPriorListening_doesNotFlagNewArtists() {
        val today = LocalDate.of(2026, 12, 9)
        val decDay = "2026-12-08"
        val onlyCurrentMonth = listOf(
            StoredBucket(
                month = "2026-12",
                tracks = listOf(
                    TrackEntry(
                        id = "t1",
                        title = "First Song",
                        artist = "Solo",
                        ms = 600_000L,
                        plays = 3,
                        days = mutableMapOf(decDay to DayStats(600_000L, 3)),
                    ),
                ),
                artists = listOf(
                    NameEntry(
                        name = "Solo",
                        ms = 600_000L,
                        plays = 3,
                        days = mutableMapOf(decDay to DayStats(600_000L, 3)),
                    ),
                ),
                days = mapOf(8 to 600_000L),
            ),
        )

        val overview = computeProfileOverview(buckets = onlyCurrentMonth, today = today)
        assertTrue(overview.month.newArtists.isEmpty())
        assertNull(tasteSummaryText(overview.genres, overview.genreMs))
    }
}
