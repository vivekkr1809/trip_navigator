package com.tripnavigator.app.data

import com.tripnavigator.app.data.db.AppDatabase
import com.tripnavigator.app.data.db.LookupStatus
import com.tripnavigator.app.data.enrich.Enricher
import com.tripnavigator.app.data.enrich.PhotoStore
import com.tripnavigator.app.data.net.Http
import com.tripnavigator.app.data.net.PlacesClient
import com.tripnavigator.app.data.net.RoutesClient
import com.tripnavigator.app.data.net.WikiClient
import com.tripnavigator.app.data.settings.AppSettings
import com.tripnavigator.parser.ParserOptions
import com.tripnavigator.parser.TripParser
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/** Enrichment against a fake Google + Wikipedia server: what gets stored, what gets reused, what it costs. */
@RunWith(RobolectricTestRunner::class)
class EnricherTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var db: AppDatabase
    private val placesCalls = AtomicInteger()
    private val routesCalls = AtomicInteger()
    private var placesStatus = 200
    private var wikiStatus = 200
    private var settings = AppSettings(apiKey = "test-key", keyFromSettings = true, monthlyLimit = 4000, dayFirst = true)
    private var tripId = 0L

    @Before fun setUp() = runTest {
        server = MockWebServer()
        server.dispatcher = FakeApis()
        server.start()
        db = inMemoryDb()
        val text = templateText()
        tripId = TripRepository(db, FakeQueue(), PhotoStore(tmp.root))
            .saveTrip(TripParser(ParserOptions(defaultYear = 2026)).parse(text), text, null)
    }

    @After fun tearDown() {
        server.close()
        db.close()
    }

    private fun enricher(): Enricher {
        val http = Http.client()
        val base = server.url("/").toString()
        return Enricher(
            db = db,
            places = PlacesClient(http, identity = null, baseUrl = base),
            routes = RoutesClient(http, identity = null, baseUrl = base),
            wiki = WikiClient(http, wikipediaBase = base, commonsBase = base),
            http = http,
            photoStore = PhotoStore(tmp.root),
            budget = ApiBudget(db.usage(), monthlyLimit = { settings.monthlyLimit }, month = { YearMonth.of(2026, 11) }),
            settings = { settings },
        )
    }

    private suspend fun usage(sku: ApiSku) = db.usage().count("2026-11", sku.name) ?: 0

    @Test fun enrichesEveryPlaceAndLegThenWorksFromCache() = runTest {
        val result = enricher().enrich(tripId, force = false)

        assertEquals(result.placesTotal, result.placesLocated)
        assertEquals(result.legsTotal, result.legsOk)
        assertTrue(result.legsTotal > 10)
        assertTrue(result.photos > 0)
        assertEquals(result.toString(), com.tripnavigator.app.data.db.EnrichStatus.DONE, result.status)
        // One Text Search per distinct place, one Compute Routes per distinct leg.
        assertEquals(result.placesTotal, placesCalls.get())
        assertEquals(result.legsTotal, routesCalls.get())
        assertEquals(result.placesTotal, usage(ApiSku.PLACES_TEXT_SEARCH))
        assertEquals(result.legsTotal, usage(ApiSku.ROUTES_COMPUTE))

        val tower = db.places().get("belém tower|lisbon")!!
        assertEquals(LookupStatus.FOUND.name, tower.status)
        assertNotNull(tower.lat)
        assertEquals("Belém Tower", tower.wikiTitle)
        assertTrue(tower.funFacts!!.contains("1519"))
        val photos = db.places().getPhotos(tower.key)
        assertEquals(3, photos.size)
        photos.forEach { assertTrue(PhotoStore(tmp.root).resolve(it.localPath).length() > 0) }

        // Opening or refreshing the trip again costs nothing: everything is cached locally.
        val again = enricher().enrich(tripId, force = false)
        assertEquals(result.placesTotal, placesCalls.get())
        assertEquals(result.legsTotal, routesCalls.get())
        assertEquals(result.legsOk, again.legsOk)
    }

    @Test fun stopsCallingGoogleAtTheMonthlyLimit() = runTest {
        settings = settings.copy(monthlyLimit = 3)
        val result = enricher().enrich(tripId, force = false)
        assertEquals(3, placesCalls.get())
        assertEquals(3, routesCalls.get().coerceAtMost(3))
        assertTrue(result.budgetReached)
        assertTrue(result.message().contains("limit"))
    }

    @Test fun withoutAKeyUsesWikipediaOnly() = runTest {
        settings = settings.copy(apiKey = "", keyFromSettings = false)
        val result = enricher().enrich(tripId, force = false)
        assertEquals(0, placesCalls.get())
        assertEquals(0, routesCalls.get())
        assertTrue(result.keyMissing)
        assertTrue(result.placesLocated > 0) // coordinates from Wikipedia articles
        assertEquals(0, result.legsOk)
    }

    @Test fun wikipediaRateLimitIsReportedAndRetriedLater() = runTest {
        wikiStatus = 429
        val result = enricher().enrich(tripId, force = false)
        assertTrue(result.wikiThrottled)
        assertTrue(result.message().contains("Wikipedia"))
        // Lookups stay pending so the next refresh tries again; Google data is unaffected.
        assertEquals(LookupStatus.PENDING.name, db.places().get("belém tower|lisbon")!!.wikiStatus)
        assertEquals(result.placesTotal, result.placesLocated)
    }

    @Test fun aRefusedKeyStopsFurtherGoogleCalls() = runTest {
        placesStatus = 403
        val result = enricher().enrich(tripId, force = false)
        assertEquals(1, placesCalls.get())
        assertEquals("API key not valid", result.googleError)
        assertFalse(result.message().isBlank())
    }

    /** Places, Routes, Wikipedia and image downloads, all answered from one fake server. */
    private inner class FakeApis : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val url = request.url
            val path = url.encodedPath
            if (wikiStatus != 200 && (path == "/w/api.php" || path.startsWith("/api/rest_v1"))) {
                return MockResponse.Builder().code(wikiStatus).body("You are making too many requests").build()
            }
            return when {
                path == "/v1/places:searchText" -> {
                    placesCalls.incrementAndGet()
                    if (placesStatus != 200) {
                        return json("""{"error":{"code":403,"message":"API key not valid","status":"PERMISSION_DENIED"}}""", placesStatus)
                    }
                    val q = Json.parseToJsonElement(request.body!!.utf8()).jsonObject["textQuery"]!!.jsonPrimitive.content
                    val name = q.substringBefore(",")
                    val (lat, lng) = coords(q)
                    json("""{"places":[{"id":"pid-${abs(q.hashCode())}","displayName":{"text":"$name"},"formattedAddress":"$q",""" +
                        """"location":{"latitude":$lat,"longitude":$lng},"types":["tourist_attraction"]}]}""")
                }
                path == "/directions/v2:computeRoutes" -> {
                    routesCalls.incrementAndGet()
                    json("""{"routes":[{"distanceMeters":12345,"duration":"1260s"}]}""")
                }
                path == "/w/api.php" && url.queryParameter("list") == "geosearch" -> json("""{"query":{"geosearch":[]}}""")
                path == "/w/api.php" && url.queryParameter("generator") == "geosearch" -> json("""{"query":{"pages":[]}}""")
                path == "/w/api.php" && url.queryParameter("generator") == "search" -> {
                    val title = url.queryParameter("gsrsearch")!!.substringBefore(",")
                    json("""{"query":{"pages":[{"title":"$title","index":1}]}}""")
                }
                path == "/w/api.php" && url.queryParameter("prop") == "extracts" -> json(
                    """{"query":{"pages":[{"title":"x","extract":"A short intro. It was built between 1514 and 1519 """ +
                        """as part of the city's defences. It is a UNESCO World Heritage Site."}]}}""",
                )
                path == "/w/api.php" && url.queryParameter("generator") == "images" -> {
                    val pages = (1..5).joinToString(",") { i ->
                        """{"title":"File:Photo_$i.jpg","imageinfo":[{"thumburl":"${server.url("/img/photo$i.jpg")}",""" +
                            """"descriptionurl":"https://commons.example/File:Photo_$i.jpg","width":1280,"height":853,""" +
                            """"mime":"image/jpeg","extmetadata":{"Artist":{"value":"<a href=\"x\">Jane Doe</a>"},""" +
                            """"LicenseShortName":{"value":"CC BY-SA 4.0"}}}]}"""
                    }
                    json("""{"query":{"pages":[$pages,{"title":"File:Flag_of_Portugal.svg","imageinfo":[{"url":"x","mime":"image/svg+xml","width":900,"height":600}]}]}}""")
                }
                path.startsWith("/api/rest_v1/page/summary/") -> {
                    val title = java.net.URLDecoder.decode(path.removePrefix("/api/rest_v1/page/summary/"), "UTF-8").replace('_', ' ')
                    json(
                        """{"type":"standard","title":"$title","description":"Landmark in Portugal","extract":"$title is a famous place.",""" +
                            """"originalimage":{"source":"${server.url("/img/photo3.jpg")}"},"coordinates":{"lat":38.69,"lon":-9.21},""" +
                            """"content_urls":{"mobile":{"page":"https://en.m.wikipedia.org/wiki/x"}}}""",
                    )
                }
                path.startsWith("/img/") -> MockResponse.Builder().body(Buffer().write(ByteArray(2048) { it.toByte() })).build()
                else -> {
                    println("UNMATCHED ${request.method} $url")
                    MockResponse.Builder().code(404).build()
                }
            }
        }

        private fun json(body: String, code: Int = 200) =
            MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build()

        private fun coords(q: String): Pair<Double, Double> {
            val h = abs(q.hashCode())
            return (38.0 + (h % 1000) / 1000.0) to (-9.5 + (h / 1000 % 1000) / 1000.0)
        }
    }
}
