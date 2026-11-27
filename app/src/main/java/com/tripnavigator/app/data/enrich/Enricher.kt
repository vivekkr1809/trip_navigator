package com.tripnavigator.app.data.enrich

import com.tripnavigator.app.data.ApiBudget
import com.tripnavigator.app.data.ApiSku
import com.tripnavigator.app.data.db.AppDatabase
import com.tripnavigator.app.data.db.EnrichStatus
import com.tripnavigator.app.data.db.LegEntity
import com.tripnavigator.app.data.db.LookupStatus
import com.tripnavigator.app.data.db.PhotoEntity
import com.tripnavigator.app.data.db.PlaceEntity
import com.tripnavigator.app.data.db.StopEntity
import com.tripnavigator.app.data.net.ApiException
import com.tripnavigator.app.data.net.LatLngJson
import com.tripnavigator.app.data.net.PlacesClient
import com.tripnavigator.app.data.net.RoutesClient
import com.tripnavigator.app.data.net.WikiClient
import com.tripnavigator.app.data.net.WikiImage
import com.tripnavigator.app.data.net.Waypoint
import com.tripnavigator.app.data.net.fetchBytes
import com.tripnavigator.app.data.settings.AppSettings
import com.tripnavigator.parser.Legs
import com.tripnavigator.parser.StopKind
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class EnrichProgress(val done: Int, val total: Int, val label: String)

data class EnrichResult(
    val placesTotal: Int,
    val placesLocated: Int,
    val placesWithInfo: Int,
    val photos: Int,
    val legsTotal: Int,
    val legsOk: Int,
    val keyMissing: Boolean,
    val budgetReached: Boolean,
    val googleError: String?,
    val networkErrors: Int,
    /** Wikipedia asked us to slow down (HTTP 429); remaining facts and photos wait for the next refresh. */
    val wikiThrottled: Boolean = false,
) {
    val status: EnrichStatus
        get() = when {
            networkErrors > 0 && placesLocated == 0 -> EnrichStatus.FAILED
            placesLocated == placesTotal && legsOk == legsTotal && networkErrors == 0 && googleError == null &&
                !wikiThrottled -> EnrichStatus.DONE
            else -> EnrichStatus.PARTIAL
        }

    fun message(): String = buildString {
        append("Found $placesLocated of $placesTotal places")
        append(" · $photos photos")
        if (legsTotal > 0) append(" · $legsOk of $legsTotal drive times")
        when {
            googleError != null -> append("\nGoogle refused the request: $googleError")
            keyMissing -> append("\nAdd a Google Maps API key in Settings to get exact locations and drive times.")
        }
        if (budgetReached) append("\nThis month's Google call limit was reached. You can raise it in Settings.")
        if (wikiThrottled) append("\nWikipedia is busy, so some photos and facts will be fetched on the next refresh.")
        if (networkErrors > 0) append("\nSome lookups failed (no connection?). Tap Refresh to try again.")
    }
}

/**
 * Fills in what the plan text can't: map locations (Google Places), typical drive times
 * (Google Routes), and facts and photos (Wikipedia / Wikimedia Commons). Everything is written
 * to the local database, so the trip works offline afterwards. Already-known data is reused.
 */
class Enricher(
    private val db: AppDatabase,
    private val places: PlacesClient,
    private val routes: RoutesClient,
    private val wiki: WikiClient,
    private val http: OkHttpClient,
    private val photoStore: PhotoStore,
    private val budget: ApiBudget,
    private val settings: suspend () -> AppSettings,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val placeDao = db.places()

    private inner class Run(val apiKey: String, val force: Boolean) {
        var keyMissing = false
        var budgetReached = false
        var googleError: String? = null
        var networkErrors = 0
        var wikiThrottled = false
    }

    suspend fun enrich(tripId: Long, force: Boolean, onProgress: suspend (EnrichProgress) -> Unit = {}): EnrichResult {
        val run = Run(settings().apiKey, force)
        val stops = db.trips().getStops(tripId)
        val navigable = stops.filter { it.placeKey != null }

        // Hotels and airports first: their coordinates bias the search for that day's other stops.
        val ordered = navigable.sortedBy { if (StopKind.valueOf(it.kind) == StopKind.PLACE) 1 else 0 }
            .distinctBy { it.placeKey }
        val dayHotel = stops.groupBy { it.dayId }.mapValues { (_, s) ->
            s.firstOrNull { it.kind == StopKind.HOTEL_END.name || it.kind == StopKind.HOTEL_START.name }?.placeKey
        }
        val legPairs = stops.groupBy { it.dayId }.values.flatMap { day ->
            Legs.drivingPairs(day, { StopKind.valueOf(it.kind) }, { it.placeKey })
                .map { (a, b) -> day[a].placeKey!! to day[b].placeKey!! }
        }.distinct()

        val total = ordered.size + legPairs.size
        var done = 0
        var located = 0
        var withInfo = 0
        var photos = 0

        for (stop in ordered) {
            onProgress(EnrichProgress(done, total, "Looking up ${stop.label}"))
            var place = placeDao.get(stop.placeKey!!) ?: continue
            place = lookUpOnGoogle(run, place, dayHotel[stop.dayId]?.takeIf { it != place.key })
            place = lookUpOnWikipedia(run, place, stop)
            if (place.lat != null) located++
            if (!place.summary.isNullOrBlank()) withInfo++
            photos += placeDao.getPhotos(place.key).size
            done++
        }

        var legsOk = 0
        for ((from, to) in legPairs) {
            onProgress(EnrichProgress(done, total, "Drive times"))
            if (driveTime(run, from, to)) legsOk++
            done++
        }
        onProgress(EnrichProgress(total, total, "Done"))

        return EnrichResult(
            placesTotal = ordered.size, placesLocated = located, placesWithInfo = withInfo, photos = photos,
            legsTotal = legPairs.size, legsOk = legsOk, keyMissing = run.keyMissing,
            budgetReached = run.budgetReached, googleError = run.googleError, networkErrors = run.networkErrors,
            wikiThrottled = run.wikiThrottled,
        )
    }

    // ---- Google Places ---------------------------------------------------------------------

    private suspend fun lookUpOnGoogle(run: Run, place: PlaceEntity, biasKey: String?): PlaceEntity {
        val stale = place.googleFetchedAt?.let { now() - it > GOOGLE_REFRESH_MS } ?: true
        val status = LookupStatus.valueOf(place.status)
        val wanted = run.force || status == LookupStatus.PENDING || status == LookupStatus.ERROR ||
            status == LookupStatus.SKIPPED || (status == LookupStatus.FOUND && stale)
        if (!wanted) return place

        val updated = when {
            run.apiKey.isBlank() -> {
                run.keyMissing = true
                place.copy(status = LookupStatus.SKIPPED.name)
            }
            run.googleError != null -> return place
            !budget.tryAcquire(ApiSku.PLACES_TEXT_SEARCH) -> {
                run.budgetReached = true
                return place
            }
            else -> try {
                val bias = biasKey?.let { placeDao.get(it) }?.takeIf { it.lat != null && it.lng != null }
                    ?.let { LatLngJson(it.lat!!, it.lng!!) }
                val result = places.searchText(run.apiKey, PlaceKeys.searchText(place.query, place.cityHint), bias)
                if (result != null) {
                    place.copy(
                        status = LookupStatus.FOUND.name,
                        googlePlaceId = result.id,
                        name = result.displayName?.text,
                        address = result.formattedAddress,
                        lat = result.location?.latitude,
                        lng = result.location?.longitude,
                        types = result.types.joinToString(","),
                        googleFetchedAt = now(),
                        lastError = null,
                    )
                } else {
                    place.copy(status = LookupStatus.NOT_FOUND.name, googleFetchedAt = now(), lastError = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isPermanent) run.googleError = e.message else run.networkErrors++
                place.copy(status = LookupStatus.ERROR.name, lastError = e.message)
            } catch (e: IOException) {
                run.networkErrors++
                place.copy(status = LookupStatus.ERROR.name, lastError = e.message)
            }
        }
        placeDao.update(updated)
        return updated
    }

    // ---- Wikipedia & Commons -----------------------------------------------------------------

    private suspend fun lookUpOnWikipedia(run: Run, place: PlaceEntity, stop: StopEntity): PlaceEntity {
        val status = LookupStatus.valueOf(place.wikiStatus)
        val wanted = run.force || status == LookupStatus.PENDING || status == LookupStatus.ERROR
        if (!wanted || run.wikiThrottled) return place
        budget.tryAcquire(ApiSku.WIKIPEDIA)

        return try {
            val names = listOfNotNull(stop.label, place.query, place.name).distinct()
            fun score(title: String) = names.maxOf { TextMatch.similarity(it, title) }

            val title = findArticle(place, ::score)
            val summary = title?.let { wiki.summary(it) }?.takeUnless { it.isDisambiguation }
            val kind = StopKind.valueOf(stop.kind)
            val updated: PlaceEntity
            val images: List<WikiImage>
            if (summary != null) {
                val intro = wiki.intro(summary.title)
                updated = place.copy(
                    wikiStatus = LookupStatus.FOUND.name,
                    wikiTitle = summary.title,
                    wikiUrl = summary.pageUrl,
                    description = summary.description,
                    summary = summary.extract,
                    intro = intro,
                    funFacts = FunFacts.pick(intro, summary.extract).joinToString("\n").ifEmpty { null },
                    lat = place.lat ?: summary.lat,
                    lng = place.lng ?: summary.lng,
                    wikiFetchedAt = now(),
                )
                val all = wiki.articleImages(summary.title)
                val lead = summary.leadImageFile
                images = all.sortedByDescending { lead != null && it.fileTitle.replace(' ', '_') == lead }
            } else {
                updated = place.copy(wikiStatus = LookupStatus.NOT_FOUND.name, wikiFetchedAt = now())
                // No article: show photos taken right next to the place, but not for hotels/airports,
                // where "nearby" photos are rarely of the place itself.
                images = if (kind == StopKind.PLACE && updated.lat != null && updated.lng != null) {
                    wiki.nearbyPhotos(updated.lat, updated.lng)
                } else {
                    emptyList()
                }
            }
            placeDao.update(updated)
            savePhotos(updated.key, images.take(MAX_PHOTOS))
            updated
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.code == 429 || e.code == 403) {
                // Rate limited: stop asking Wikipedia for this run and leave the place pending.
                run.wikiThrottled = true
                place
            } else {
                run.networkErrors++
                place.copy(wikiStatus = LookupStatus.ERROR.name, lastError = e.message).also { placeDao.update(it) }
            }
        } catch (e: IOException) {
            run.networkErrors++
            place.copy(wikiStatus = LookupStatus.ERROR.name, lastError = e.message).also { placeDao.update(it) }
        }
    }

    private suspend fun findArticle(place: PlaceEntity, score: (String) -> Double): String? {
        val lat = place.lat
        val lng = place.lng
        if (lat != null && lng != null) {
            val hits = wiki.geosearch(lat, lng, radiusM = 1_500)
            val best = hits.maxByOrNull { score(it.title) }
            if (best != null && score(best.title) >= MATCH) return best.title
            // A landmark whose article has a different name ("Oceanário de Lisboa" → "Lisbon Oceanarium"):
            // trust an article sitting right on top of it.
            val nearest = hits.minByOrNull { it.distanceM }
            if (nearest != null && nearest.distanceM <= 120 && isLandmark(place.types)) return nearest.title
        }
        val hits = wiki.search(PlaceKeys.searchText(place.name ?: place.query, place.cityHint))
        return hits.firstOrNull { h ->
            score(h.title) >= MATCH &&
                (lat == null || lng == null || h.lat == null || h.lng == null || distanceKm(lat, lng, h.lat, h.lng) < 30)
        }?.title
    }

    private suspend fun savePhotos(key: String, images: List<WikiImage>) {
        placeDao.getPhotos(key).forEach { photoStore.delete(it.localPath) }
        placeDao.deletePhotos(key)
        val dir = photoStore.dirFor(key)
        val saved = images.mapIndexedNotNull { i, img ->
            try {
                val bytes = http.fetchBytes(Request.Builder().url(img.thumbUrl).build(), MAX_PHOTO_BYTES)
                val ext = img.thumbUrl.substringBefore('?').substringAfterLast('.', "jpg").lowercase().take(4)
                val path = "$dir/$i.$ext"
                photoStore.write(path, bytes)
                PhotoEntity(
                    placeKey = key, position = i, localPath = path, sourceUrl = img.thumbUrl,
                    pageUrl = img.pageUrl, author = img.author, license = img.license,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                null
            }
        }
        if (saved.isNotEmpty()) placeDao.insertPhotos(saved)
    }

    // ---- Google Routes -----------------------------------------------------------------------

    private suspend fun driveTime(run: Run, fromKey: String, toKey: String): Boolean {
        val existing = placeDao.getLeg(fromKey, toKey)
        if (!run.force && existing != null && existing.status in setOf(LEG_OK, LEG_NO_ROUTE)) return existing.status == LEG_OK
        val a = placeDao.get(fromKey)
        val b = placeDao.get(toKey)
        if (a?.lat == null || a.lng == null || b?.lat == null || b.lng == null) return existing?.status == LEG_OK
        when {
            run.apiKey.isBlank() -> { run.keyMissing = true; return false }
            run.googleError != null -> return existing?.status == LEG_OK
            !budget.tryAcquire(ApiSku.ROUTES_COMPUTE) -> { run.budgetReached = true; return existing?.status == LEG_OK }
        }
        return try {
            val r = routes.drive(run.apiKey, Waypoint(a.googlePlaceId, a.lat, a.lng), Waypoint(b.googlePlaceId, b.lat, b.lng))
            placeDao.upsertLeg(
                LegEntity(fromKey, toKey, "DRIVE", r?.durationSec, r?.distanceM, if (r != null) LEG_OK else LEG_NO_ROUTE, now()),
            )
            r != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isPermanent) run.googleError = e.message else run.networkErrors++
            existing?.status == LEG_OK
        } catch (_: IOException) {
            run.networkErrors++
            existing?.status == LEG_OK
        }
    }

    companion object {
        const val LEG_OK = "OK"
        const val LEG_NO_ROUTE = "NO_ROUTE"
        private const val MATCH = 0.5
        private const val MAX_PHOTOS = 3
        private const val MAX_PHOTO_BYTES = 8L * 1024 * 1024
        /** Google allows caching coordinates for up to 30 days; refresh after that. */
        private const val GOOGLE_REFRESH_MS = 30L * 24 * 60 * 60 * 1000

        private val LANDMARK_TYPES = setOf(
            "tourist_attraction", "museum", "art_gallery", "church", "place_of_worship", "park", "aquarium", "zoo",
            "amusement_park", "historical_landmark", "historical_place", "monument", "cultural_landmark",
            "natural_feature", "castle", "national_park", "stadium", "university", "airport", "library",
            "observation_deck", "plaza", "bridge", "beach", "garden", "botanical_garden",
        )

        fun isLandmark(types: String?) = types?.split(',')?.any { it in LANDMARK_TYPES } == true

        fun distanceKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val r = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLng = Math.toRadians(lng2 - lng1)
            val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
            return 2 * r * asin(sqrt(h))
        }
    }
}
