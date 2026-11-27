package com.tripnavigator.app.data.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class GeoHit(val title: String, val distanceM: Double)
data class SearchHit(val title: String, val lat: Double?, val lng: Double?)

data class WikiSummary(
    val title: String,
    val description: String?,
    val extract: String?,
    val pageUrl: String?,
    val leadImageFile: String?,
    val lat: Double?,
    val lng: Double?,
    val isDisambiguation: Boolean,
)

data class WikiImage(
    val fileTitle: String,
    val thumbUrl: String,
    val pageUrl: String?,
    val author: String?,
    val license: String?,
)

/**
 * Wikipedia and Wikimedia Commons: free, openly licensed text and photos that may be stored on
 * the device (with attribution), unlike most Google Places content.
 */
class WikiClient(
    private val http: OkHttpClient,
    private val wikipediaBase: String = "https://en.wikipedia.org/",
    private val commonsBase: String = "https://commons.wikimedia.org/",
) {
    suspend fun geosearch(lat: Double, lng: Double, radiusM: Int = 1_000, limit: Int = 15): List<GeoHit> {
        val url = api(wikipediaBase)
            .addQueryParameter("list", "geosearch")
            .addQueryParameter("gscoord", "$lat|$lng")
            .addQueryParameter("gsradius", radiusM.coerceIn(10, 10_000).toString())
            .addQueryParameter("gslimit", limit.toString())
            .addQueryParameter("gsnamespace", "0")
            .build()
        val r = Http.json.decodeFromString<QueryResponse>(get(url))
        return r.query?.geosearch.orEmpty().map { GeoHit(it.title, it.dist ?: 0.0) }
    }

    /** Full-text search, with coordinates of each result when the article has them. */
    suspend fun search(text: String, limit: Int = 5): List<SearchHit> {
        val url = api(wikipediaBase)
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrsearch", text)
            .addQueryParameter("gsrlimit", limit.toString())
            .addQueryParameter("gsrnamespace", "0")
            .addQueryParameter("prop", "coordinates")
            .build()
        val pages = Http.json.decodeFromString<QueryResponse>(get(url)).query?.pages.orEmpty()
        return pages.sortedBy { it.index ?: Int.MAX_VALUE }.map { p ->
            val c = p.coordinates?.firstOrNull()
            SearchHit(p.title, c?.lat, c?.lon)
        }
    }

    suspend fun summary(title: String): WikiSummary? {
        val url = wikipediaBase.toHttpUrl().newBuilder()
            .addPathSegments("api/rest_v1/page/summary")
            .addPathSegment(title.replace(' ', '_'))
            .build()
        val s = try {
            Http.json.decodeFromString<SummaryJson>(get(url))
        } catch (e: ApiException) {
            if (e.code == 404) return null else throw e
        }
        return WikiSummary(
            title = s.title ?: title,
            description = s.description,
            extract = s.extract,
            pageUrl = s.contentUrls?.mobile?.page ?: s.contentUrls?.desktop?.page,
            leadImageFile = (s.originalImage?.source ?: s.thumbnail?.source)?.let(::fileNameFromUrl),
            lat = s.coordinates?.lat,
            lng = s.coordinates?.lon,
            isDisambiguation = s.type == "disambiguation",
        )
    }

    /** The article's lead section as plain text: the source for fun facts. */
    suspend fun intro(title: String): String? {
        val url = api(wikipediaBase)
            .addQueryParameter("prop", "extracts")
            .addQueryParameter("exintro", "1")
            .addQueryParameter("explaintext", "1")
            .addQueryParameter("titles", title)
            .build()
        return Http.json.decodeFromString<QueryResponse>(get(url)).query?.pages?.firstOrNull()?.extract
    }

    /** Photos used in an article, largest-first candidates filtered to real photographs. */
    suspend fun articleImages(title: String, thumbWidth: Int = 1280): List<WikiImage> {
        val url = api(wikipediaBase)
            .addQueryParameter("generator", "images")
            .addQueryParameter("titles", title)
            .addQueryParameter("gimlimit", "40")
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|size|mime|extmetadata")
            .addQueryParameter("iiurlwidth", thumbWidth.toString())
            .addQueryParameter("iiextmetadatafilter", "Artist|LicenseShortName")
            .build()
        return images(get(url))
    }

    /** Photos on Commons taken near a point, for places that have no Wikipedia article. */
    suspend fun nearbyPhotos(lat: Double, lng: Double, radiusM: Int = 150, thumbWidth: Int = 1280): List<WikiImage> {
        val url = api(commonsBase)
            .addQueryParameter("generator", "geosearch")
            .addQueryParameter("ggscoord", "$lat|$lng")
            .addQueryParameter("ggsradius", radiusM.toString())
            .addQueryParameter("ggslimit", "20")
            .addQueryParameter("ggsnamespace", "6")
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|size|mime|extmetadata")
            .addQueryParameter("iiurlwidth", thumbWidth.toString())
            .addQueryParameter("iiextmetadatafilter", "Artist|LicenseShortName")
            .build()
        return images(get(url))
    }

    private fun images(body: String): List<WikiImage> {
        val pages = Http.json.decodeFromString<QueryResponse>(body).query?.pages.orEmpty()
        return pages.mapNotNull { p ->
            val info = p.imageinfo?.firstOrNull() ?: return@mapNotNull null
            if (info.mime !in PHOTO_MIMES) return@mapNotNull null
            if ((info.width ?: 0) < 500 || (info.height ?: 0) < 300) return@mapNotNull null
            if (NOT_A_PHOTO.containsMatchIn(p.title)) return@mapNotNull null
            WikiImage(
                fileTitle = p.title.removePrefix("File:"),
                thumbUrl = info.thumburl ?: info.url ?: return@mapNotNull null,
                pageUrl = info.descriptionurl,
                author = info.extmetadata?.artist?.value?.let(::stripHtml)?.take(120),
                license = info.extmetadata?.license?.value,
            )
        }
    }

    private suspend fun get(url: HttpUrl): String = http.fetch(Request.Builder().url(url).build())

    private fun api(base: String) = base.toHttpUrl().newBuilder()
        .addPathSegments("w/api.php")
        .addQueryParameter("action", "query")
        .addQueryParameter("format", "json")
        .addQueryParameter("formatversion", "2")

    companion object {
        private val PHOTO_MIMES = setOf("image/jpeg", "image/png", "image/webp")
        private val NOT_A_PHOTO = Regex(
            """logo|icon|flag|coat[ _]of[ _]arms|seal|symbol|signature|locator|location[ _]map|\bmap\b|""" +
                """plan\b|diagram|commons-|wikidata|disambig|portal|pictogram|emblem|escudo|bras[aã]o""",
            RegexOption.IGNORE_CASE,
        )

        fun stripHtml(s: String): String = s.replace(Regex("<[^>]+>"), "").replace("&amp;", "&")
            .replace("&quot;", "\"").replace("&#39;", "'").replace(Regex("\\s+"), " ").trim()

        /** "…/thumb/a/ab/Belem_Tower.jpg/320px-Belem_Tower.jpg" → "Belem_Tower.jpg" */
        fun fileNameFromUrl(url: String): String {
            val parts = url.substringBefore('?').split('/')
            val thumbIndex = parts.indexOf("thumb")
            val name = if (thumbIndex >= 0 && parts.size > thumbIndex + 3) parts[thumbIndex + 3] else parts.last()
            return java.net.URLDecoder.decode(name, "UTF-8").replace(' ', '_')
        }
    }
}

// ---- JSON shapes (formatversion=2) --------------------------------------------------------

@Serializable private data class QueryResponse(val query: QueryJson? = null)

@Serializable
private data class QueryJson(
    val geosearch: List<GeoJson>? = null,
    val pages: List<PageJson>? = null,
)

@Serializable private data class GeoJson(val title: String, val dist: Double? = null)
@Serializable private data class CoordJson(val lat: Double, val lon: Double)

@Serializable
private data class PageJson(
    val title: String,
    val index: Int? = null,
    val extract: String? = null,
    val coordinates: List<CoordJson>? = null,
    val imageinfo: List<ImageInfoJson>? = null,
)

@Serializable
private data class ImageInfoJson(
    val url: String? = null,
    val thumburl: String? = null,
    val descriptionurl: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val mime: String? = null,
    val extmetadata: ExtMetadataJson? = null,
)

@Serializable
private data class ExtMetadataJson(
    @SerialName("Artist") val artist: MetaValue? = null,
    @SerialName("LicenseShortName") val license: MetaValue? = null,
)

@Serializable private data class MetaValue(val value: String? = null)

@Serializable private data class ImageJson(val source: String? = null)
@Serializable private data class PageUrlJson(val page: String? = null)
@Serializable private data class ContentUrlsJson(val mobile: PageUrlJson? = null, val desktop: PageUrlJson? = null)

@Serializable
private data class SummaryJson(
    val type: String? = null,
    val title: String? = null,
    val description: String? = null,
    val extract: String? = null,
    val thumbnail: ImageJson? = null,
    @SerialName("originalimage") val originalImage: ImageJson? = null,
    @SerialName("content_urls") val contentUrls: ContentUrlsJson? = null,
    val coordinates: CoordJson? = null,
)
