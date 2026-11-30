// Copyright (C) 2026 GeekPigeon
package io.geekpigeon.midiplayer.core.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        SongEntity::class,
        TrackEntity::class,
        MixerPresetEntity::class,
        SoundFontFileEntity::class,
        PlayQueueEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(TrackConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun trackDao(): TrackDao
    abstract fun mixerPresetDao(): MixerPresetDao
    abstract fun soundFontDao(): SoundFontDao
    abstract fun playQueueDao(): PlayQueueDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "midipigeon.db",
                ).build().also { instance = it }
            }
    }
}
