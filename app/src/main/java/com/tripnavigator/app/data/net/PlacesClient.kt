package com.tripnavigator.app.data.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable data class LatLngJson(val latitude: Double, val longitude: Double)
@Serializable data class LocalizedText(val text: String? = null)

@Serializable
data class PlaceJson(
    val id: String,
    val displayName: LocalizedText? = null,
    val formattedAddress: String? = null,
    val location: LatLngJson? = null,
    val types: List<String> = emptyList(),
)

@Serializable private data class Circle(val center: LatLngJson, val radius: Double)
@Serializable private data class LocationBias(val circle: Circle)

@Serializable
private data class SearchTextRequest(
    val textQuery: String,
    val pageSize: Int = 1,
    val languageCode: String = "en",
    val locationBias: LocationBias? = null,
)

@Serializable private data class SearchTextResponse(val places: List<PlaceJson> = emptyList())

/**
 * Places API (New) Text Search. The field mask asks only for what the app stores; these fields
 * are billed as "Text Search Pro" (5,000 free calls a month).
 */
class PlacesClient(
    private val http: OkHttpClient,
    private val identity: AppIdentity?,
    private val baseUrl: String = "https://places.googleapis.com/",
) {
    suspend fun searchText(apiKey: String, query: String, bias: LatLngJson? = null, biasRadiusM: Double = 50_000.0): PlaceJson? {
        val body = Http.json.encodeToString(
            SearchTextRequest(textQuery = query, locationBias = bias?.let { LocationBias(Circle(it, biasRadiusM)) }),
        )
        val request = Request.Builder()
            .url(baseUrl + "v1/places:searchText")
            .post(body.toRequestBody(JSON))
            .header("X-Goog-Api-Key", apiKey)
            .header("X-Goog-FieldMask", FIELD_MASK)
            .googleAppHeaders(identity)
            .build()
        return Http.json.decodeFromString<SearchTextResponse>(http.fetch(request)).places.firstOrNull()
    }

    companion object {
        const val FIELD_MASK = "places.id,places.displayName,places.formattedAddress,places.location,places.types"
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

internal fun Request.Builder.googleAppHeaders(identity: AppIdentity?): Request.Builder = apply {
    if (identity != null) {
        header("X-Android-Package", identity.packageName)
        identity.certSha1?.let { header("X-Android-Cert", it) }
    }
}
