package com.tripnavigator.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY CASE WHEN startDate IS NULL THEN 1 ELSE 0 END, startDate DESC, createdAt DESC")
    fun observeTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :id")
    fun observeTrip(id: Long): Flow<TripEntity?>

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun getTrip(id: Long): TripEntity?

    @Insert
    suspend fun insertTrip(trip: TripEntity): Long

    @Update
    suspend fun updateTrip(trip: TripEntity)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun deleteTrip(id: Long)

    @Query("UPDATE trips SET enrichStatus = :status, enrichMessage = :message, enrichedAt = COALESCE(:at, enrichedAt) WHERE id = :id")
    suspend fun setEnrichStatus(id: Long, status: String, message: String?, at: Long?)

    @Query("SELECT * FROM days WHERE tripId = :tripId ORDER BY position")
    fun observeDays(tripId: Long): Flow<List<DayEntity>>

    @Query("SELECT * FROM days WHERE tripId = :tripId ORDER BY position")
    suspend fun getDays(tripId: Long): List<DayEntity>

    @Insert
    suspend fun insertDay(day: DayEntity): Long

    @Query("DELETE FROM days WHERE tripId = :tripId")
    suspend fun deleteDays(tripId: Long)

    @Query("SELECT * FROM stops WHERE tripId = :tripId ORDER BY dayId, position")
    fun observeStops(tripId: Long): Flow<List<StopEntity>>

    @Query("SELECT * FROM stops WHERE tripId = :tripId ORDER BY dayId, position")
    suspend fun getStops(tripId: Long): List<StopEntity>

    @Insert
    suspend fun insertStops(stops: List<StopEntity>)

    @Query("SELECT COUNT(*) FROM stops WHERE tripId = :tripId AND placeKey IS NOT NULL")
    fun observeStopCount(tripId: Long): Flow<Int>
}

@Dao
interface PlaceDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(places: List<PlaceEntity>)

    @Query("SELECT * FROM places WHERE `key` = :key")
    suspend fun get(key: String): PlaceEntity?

    @Query("SELECT * FROM places WHERE `key` = :key")
    fun observe(key: String): Flow<PlaceEntity?>

    @Update
    suspend fun update(place: PlaceEntity)

    @Query("SELECT * FROM places WHERE `key` IN (SELECT placeKey FROM stops WHERE tripId = :tripId)")
    fun observeForTrip(tripId: Long): Flow<List<PlaceEntity>>

    @Insert
    suspend fun insertPhotos(photos: List<PhotoEntity>)

    @Query("DELETE FROM photos WHERE placeKey = :key")
    suspend fun deletePhotos(key: String)

    @Query("SELECT * FROM photos WHERE placeKey = :key ORDER BY position")
    suspend fun getPhotos(key: String): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE placeKey = :key ORDER BY position")
    fun observePhotos(key: String): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE placeKey IN (SELECT placeKey FROM stops WHERE tripId = :tripId) ORDER BY placeKey, position")
    fun observePhotosForTrip(tripId: Long): Flow<List<PhotoEntity>>

    @Query("DELETE FROM photos")
    suspend fun deleteAllPhotos()

    @Query("UPDATE places SET wikiStatus = 'PENDING', wikiFetchedAt = NULL")
    suspend fun resetWikiData()

    @Query("SELECT * FROM legs WHERE fromKey = :from AND toKey = :to AND mode = :mode")
    suspend fun getLeg(from: String, to: String, mode: String = "DRIVE"): LegEntity?

    @Upsert
    suspend fun upsertLeg(leg: LegEntity)

    @Query("SELECT * FROM legs WHERE fromKey IN (SELECT placeKey FROM stops WHERE tripId = :tripId)")
    fun observeLegsForTrip(tripId: Long): Flow<List<LegEntity>>

    /** Places and legs no trip uses any more (after a trip is deleted or edited). */
    @Query("DELETE FROM places WHERE `key` NOT IN (SELECT placeKey FROM stops WHERE placeKey IS NOT NULL)")
    suspend fun deleteUnusedPlaces()

    @Query("SELECT localPath FROM photos WHERE placeKey NOT IN (SELECT placeKey FROM stops WHERE placeKey IS NOT NULL)")
    suspend fun unusedPhotoPaths(): List<String>
}

@Dao
interface UsageDao {
    @Query("SELECT count FROM api_usage WHERE month = :month AND sku = :sku")
    suspend fun count(month: String, sku: String): Int?

    @Query("INSERT OR IGNORE INTO api_usage(month, sku, count) VALUES (:month, :sku, 0)")
    suspend fun ensureRow(month: String, sku: String)

    @Query("UPDATE api_usage SET count = count + 1 WHERE month = :month AND sku = :sku")
    suspend fun incrementExisting(month: String, sku: String)

    @Query("SELECT * FROM api_usage WHERE month = :month")
    fun observeMonth(month: String): Flow<List<ApiUsageEntity>>
}
