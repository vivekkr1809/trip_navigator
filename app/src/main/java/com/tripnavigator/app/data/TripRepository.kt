package com.tripnavigator.app.data

import androidx.room.withTransaction
import com.tripnavigator.app.data.db.AppDatabase
import com.tripnavigator.app.data.db.DayEntity
import com.tripnavigator.app.data.db.EnrichStatus
import com.tripnavigator.app.data.db.LegEntity
import com.tripnavigator.app.data.db.PhotoEntity
import com.tripnavigator.app.data.db.PlaceEntity
import com.tripnavigator.app.data.db.StopEntity
import com.tripnavigator.app.data.db.TripEntity
import com.tripnavigator.app.data.enrich.EnrichQueue
import com.tripnavigator.app.data.enrich.PhotoStore
import com.tripnavigator.app.data.enrich.PlaceKeys
import com.tripnavigator.parser.ItineraryBuilder
import com.tripnavigator.parser.model.ParsedTrip
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.format.DateTimeFormatter

data class DayDetail(val day: DayEntity, val stops: List<StopEntity>)

/** Everything the trip and day screens show, read from the local database only. */
data class TripDetail(
    val trip: TripEntity,
    val days: List<DayDetail>,
    val places: Map<String, PlaceEntity>,
    val photos: Map<String, List<PhotoEntity>>,
    val legs: Map<Pair<String, String>, LegEntity>,
)

class TripRepository(
    private val db: AppDatabase,
    private val scheduler: EnrichQueue,
    private val photoStore: PhotoStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val trips = db.trips()
    private val places = db.places()

    fun observeTrips(): Flow<List<TripEntity>> = trips.observeTrips()

    fun observeTrip(tripId: Long): Flow<TripDetail?> = combine(
        trips.observeTrip(tripId),
        trips.observeDays(tripId),
        trips.observeStops(tripId),
        places.observeForTrip(tripId),
        combine(places.observePhotosForTrip(tripId), places.observeLegsForTrip(tripId)) { p, l -> p to l },
    ) { trip, days, stops, placeList, (photos, legs) ->
        trip ?: return@combine null
        val byDay = stops.groupBy { it.dayId }
        TripDetail(
            trip = trip,
            days = days.map { DayDetail(it, byDay[it.id].orEmpty().sortedBy { s -> s.position }) },
            places = placeList.associateBy { it.key },
            photos = photos.groupBy { it.placeKey },
            legs = legs.associateBy { it.fromKey to it.toKey },
        )
    }

    /**
     * Saves a parsed plan as a new trip, or replaces the itinerary of [existingId]. Place lookups
     * already made for any trip are reused, then background enrichment fills in the rest.
     */
    suspend fun saveTrip(parsed: ParsedTrip, sourceText: String, sourceName: String?, existingId: Long? = null): Long {
        val itinerary = ItineraryBuilder.build(parsed)
        val dates = itinerary.mapNotNull { it.date }
        val iso = DateTimeFormatter.ISO_LOCAL_DATE
        val time = DateTimeFormatter.ofPattern("HH:mm")
        val timestamp = now()

        val tripId = db.withTransaction {
            val existing = existingId?.let { trips.getTrip(it) }
            val base = TripEntity(
                id = existing?.id ?: 0,
                title = parsed.title,
                sourceText = sourceText,
                sourceName = sourceName ?: existing?.sourceName,
                notes = parsed.notes.joinToString("\n"),
                startDate = dates.minOrNull()?.format(iso),
                endDate = dates.maxOrNull()?.format(iso),
                createdAt = existing?.createdAt ?: timestamp,
                updatedAt = timestamp,
                enrichStatus = EnrichStatus.PENDING.name,
                enrichMessage = "Waiting for an internet connection to fetch places, photos and drive times.",
                enrichedAt = existing?.enrichedAt,
            )
            val id = if (existing != null) {
                trips.updateTrip(base)
                trips.deleteDays(existing.id)
                existing.id
            } else {
                trips.insertTrip(base)
            }

            val newPlaces = mutableListOf<PlaceEntity>()
            itinerary.forEachIndexed { position, day ->
                val dayId = trips.insertDay(
                    DayEntity(
                        tripId = id, position = position, number = day.number,
                        date = day.date?.format(iso), title = day.title, city = day.city,
                    ),
                )
                trips.insertStops(
                    day.stops.mapIndexed { i, stop ->
                        val key = stop.query?.let { PlaceKeys.key(it, stop.cityHint) }
                        if (key != null) newPlaces += PlaceEntity(key = key, query = stop.query!!, cityHint = stop.cityHint)
                        StopEntity(
                            tripId = id, dayId = dayId, position = i, kind = stop.kind.name, label = stop.label,
                            query = stop.query, cityHint = stop.cityHint, time = stop.time?.format(time),
                            endTime = stop.endTime?.format(time), detail = stop.detail,
                            sourceLine = stop.source?.text?.trim(), placeKey = key,
                        )
                    },
                )
            }
            places.insertIfMissing(newPlaces.distinctBy { it.key })
            id
        }
        cleanUpUnusedPlaces()
        scheduler.enqueue(tripId)
        return tripId
    }

    suspend fun getTrip(tripId: Long): TripEntity? = trips.getTrip(tripId)

    fun refresh(tripId: Long, force: Boolean) = scheduler.enqueue(tripId, force)

    suspend fun deleteTrip(tripId: Long) {
        scheduler.cancel(tripId)
        trips.deleteTrip(tripId)
        cleanUpUnusedPlaces()
    }

    /** Deletes cached places and photo files that no trip refers to any more. */
    private suspend fun cleanUpUnusedPlaces() {
        places.unusedPhotoPaths().forEach { photoStore.delete(it) }
        places.deleteUnusedPlaces()
    }

    /** Deletes every photo and forgets the Wikipedia data, so a refresh downloads them again. */
    suspend fun clearPhotoCache() {
        places.deleteAllPhotos()
        places.resetWikiData()
        photoStore.deleteAll()
    }
}
