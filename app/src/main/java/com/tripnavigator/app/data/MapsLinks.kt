package com.tripnavigator.app.data

import android.net.Uri
import com.tripnavigator.app.data.db.PlaceEntity

/**
 * Plain Google Maps URLs: free (no API call), open in the Maps app when installed, otherwise
 * in the browser. https://developers.google.com/maps/documentation/urls/get-started
 */
object MapsLinks {
    private const val BASE = "https://www.google.com/maps"

    fun place(query: String, place: PlaceEntity?): Uri = Uri.parse("$BASE/search/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("query", place?.let { p -> p.name?.let { listOfNotNull(it, p.address).joinToString(", ") } } ?: query)
        .apply { place?.googlePlaceId?.let { appendQueryParameter("query_place_id", it) } }
        .build()

    fun directions(fromQuery: String?, from: PlaceEntity?, toQuery: String, to: PlaceEntity?, navigate: Boolean = false): Uri =
        Uri.parse("$BASE/dir/").buildUpon()
            .appendQueryParameter("api", "1")
            .apply {
                if (fromQuery != null) {
                    appendQueryParameter("origin", location(fromQuery, from))
                    from?.googlePlaceId?.let { appendQueryParameter("origin_place_id", it) }
                }
            }
            .appendQueryParameter("destination", location(toQuery, to))
            .apply { to?.googlePlaceId?.let { appendQueryParameter("destination_place_id", it) } }
            .appendQueryParameter("travelmode", "driving")
            .apply { if (navigate) appendQueryParameter("dir_action", "navigate") }
            .build()

    /** The whole day as one Maps route (Maps URLs allow up to 9 stops between start and end). */
    fun dayRoute(stops: List<Pair<String, PlaceEntity?>>): Uri? {
        if (stops.size < 2) return null
        val first = stops.first()
        val last = stops.last()
        val middle = stops.subList(1, stops.size - 1).take(9)
        return directions(first.first, first.second, last.first, last.second).buildUpon()
            .apply {
                if (middle.isNotEmpty()) {
                    appendQueryParameter("waypoints", middle.joinToString("|") { (q, p) -> location(q, p) })
                }
            }
            .build()
    }

    private fun location(query: String, place: PlaceEntity?): String =
        if (place?.lat != null && place.lng != null) "${place.lat},${place.lng}" else query
}
