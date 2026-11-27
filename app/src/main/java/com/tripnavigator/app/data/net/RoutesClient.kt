package com.tripnavigator.app.data.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Either a place ID (most accurate) or coordinates. */
data class Waypoint(val placeId: String?, val lat: Double, val lng: Double)

data class RouteResult(val durationSec: Long, val distanceM: Long)

@Serializable private data class LatLngWrapper(val latLng: LatLngJson)
@Serializable private data class WaypointJson(val placeId: String? = null, val location: LatLngWrapper? = null)

@Serializable
private data class ComputeRoutesRequest(
    val origin: WaypointJson,
    val destination: WaypointJson,
    val travelMode: String = "DRIVE",
    val routingPreference: String = "TRAFFIC_UNAWARE",
    val languageCode: String = "en",
)

@Serializable private data class RouteJson(val distanceMeters: Long? = null, val duration: String? = null)
@Serializable private data class ComputeRoutesResponse(val routes: List<RouteJson> = emptyList())

/**
 * Routes API computeRoutes for a typical (traffic-unaware) drive. With this field mask and no
 * traffic it is billed as "Compute Routes Essentials" (10,000 free calls a month).
 */
class RoutesClient(
    private val http: OkHttpClient,
    private val identity: AppIdentity?,
    private val baseUrl: String = "https://routes.googleapis.com/",
) {
    /** Returns null when there is no driving route (e.g. across an ocean). */
    suspend fun drive(apiKey: String, from: Waypoint, to: Waypoint): RouteResult? {
        val body = Http.json.encodeToString(ComputeRoutesRequest(from.toJson(), to.toJson()))
        val request = Request.Builder()
            .url(baseUrl + "directions/v2:computeRoutes")
            .post(body.toRequestBody(PlacesClient.JSON))
            .header("X-Goog-Api-Key", apiKey)
            .header("X-Goog-FieldMask", FIELD_MASK)
            .googleAppHeaders(identity)
            .build()
        val route = Http.json.decodeFromString<ComputeRoutesResponse>(http.fetch(request)).routes.firstOrNull()
            ?: return null
        val seconds = route.duration?.removeSuffix("s")?.toDoubleOrNull()?.toLong() ?: return null
        return RouteResult(seconds, route.distanceMeters ?: 0)
    }

    private fun Waypoint.toJson() =
        if (placeId != null) WaypointJson(placeId = placeId) else WaypointJson(location = LatLngWrapper(LatLngJson(lat, lng)))

    companion object {
        const val FIELD_MASK = "routes.duration,routes.distanceMeters"
    }
}
