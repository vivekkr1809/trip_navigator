package com.tripnavigator.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TripEntity::class, DayEntity::class, StopEntity::class, PlaceEntity::class,
        PhotoEntity::class, LegEntity::class, ApiUsageEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trips(): TripDao
    abstract fun places(): PlaceDao
    abstract fun usage(): UsageDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "trip_navigator.db").build()
    }
}
