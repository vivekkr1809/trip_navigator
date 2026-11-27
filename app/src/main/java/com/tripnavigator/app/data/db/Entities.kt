package com.tripnavigator.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class EnrichStatus { PENDING, RUNNING, DONE, PARTIAL, FAILED }

/** Lookup state of a place. Google data is refreshed on demand; Wikipedia data is kept. */
enum class LookupStatus { PENDING, FOUND, NOT_FOUND, SKIPPED, ERROR }

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    /** The plan text as imported or last edited; re-parsed when the user edits the plan. */
    val sourceText: String,
    val sourceName: String?,
    /** Trip-level notes, one per line. */
    val notes: String,
    val startDate: String?,
    val endDate: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val enrichStatus: String = EnrichStatus.PENDING.name,
    val enrichMessage: String? = null,
    val enrichedAt: Long? = null,
)

@Entity(
    tableName = "days",
    foreignKeys = [ForeignKey(TripEntity::class, ["id"], ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")],
)
data class DayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val position: Int,
    /** "Day N" from the plan; null for a travel day added for a flight. */
    val number: Int?,
    /** ISO date (yyyy-MM-dd). */
    val date: String?,
    val title: String,
    val city: String?,
)

@Entity(
    tableName = "stops",
    foreignKeys = [ForeignKey(DayEntity::class, ["id"], ["dayId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("dayId"), Index("tripId"), Index("placeKey")],
)
data class StopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val dayId: Long,
    val position: Int,
    /** A [com.tripnavigator.parser.StopKind] name. */
    val kind: String,
    val label: String,
    val query: String?,
    val cityHint: String?,
    /** HH:mm */
    val time: String?,
    val endTime: String?,
    val detail: String?,
    val sourceLine: String?,
    /** Key into [PlaceEntity]; null for notes. */
    val placeKey: String?,
)

/**
 * A place, shared by every trip that mentions the same query, so importing or editing a trip
 * never pays twice for a lookup.
 */
@Entity(tableName = "places")
data class PlaceEntity(
    @PrimaryKey val key: String,
    val query: String,
    val cityHint: String?,
    val status: String = LookupStatus.PENDING.name,
    val googlePlaceId: String? = null,
    val name: String? = null,
    val address: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val types: String? = null,
    val googleFetchedAt: Long? = null,
    val wikiStatus: String = LookupStatus.PENDING.name,
    val wikiTitle: String? = null,
    val wikiUrl: String? = null,
    val description: String? = null,
    val summary: String? = null,
    val intro: String? = null,
    /** Up to three interesting sentences, one per line. */
    val funFacts: String? = null,
    val wikiFetchedAt: Long? = null,
    val lastError: String? = null,
)

@Entity(
    tableName = "photos",
    foreignKeys = [ForeignKey(PlaceEntity::class, ["key"], ["placeKey"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("placeKey")],
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val placeKey: String,
    val position: Int,
    /** Path relative to the app's files directory. */
    val localPath: String,
    val sourceUrl: String,
    val pageUrl: String?,
    val author: String?,
    val license: String?,
)

@Entity(tableName = "legs", primaryKeys = ["fromKey", "toKey", "mode"])
data class LegEntity(
    val fromKey: String,
    val toKey: String,
    val mode: String = "DRIVE",
    val durationSec: Long?,
    val distanceM: Long?,
    val status: String,
    val fetchedAt: Long,
)

@Entity(tableName = "api_usage", primaryKeys = ["month", "sku"])
data class ApiUsageEntity(val month: String, val sku: String, val count: Int)
