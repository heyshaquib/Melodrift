package dev.heyshaquib.melodrift.data.localdb

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        TrackFtsEntity::class,
        TrackAnalysisEntity::class,
        TrackLyricsEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class MelodriftDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun analysisDao(): AnalysisDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        private const val DB_NAME = "melodrift.db"

        fun create(context: Context): MelodriftDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                MelodriftDatabase::class.java,
                DB_NAME,
            ).build()

        fun createInMemory(context: Context): MelodriftDatabase =
            Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                MelodriftDatabase::class.java,
            ).allowMainThreadQueries().build()
    }
}
