package com.tripnavigator.app.data

import com.tripnavigator.app.data.enrich.Enricher
import com.tripnavigator.app.data.enrich.PhotoStore
import com.tripnavigator.app.data.net.Http
import com.tripnavigator.app.data.net.PlacesClient
import com.tripnavigator.app.data.net.RoutesClient
import com.tripnavigator.app.data.net.WikiClient
import com.tripnavigator.app.data.settings.AppSettings
import com.tripnavigator.parser.ParserOptions
import com.tripnavigator.parser.TripParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Talks to the real Wikipedia/Commons APIs to catch response-shape changes. Off by default;
 * run with: ./gradlew :app:testDebugUnitTest -PliveTests --tests '*LiveWikipediaTest'
 */
@RunWith(RobolectricTestRunner::class)
class LiveWikipediaTest {
    @get:Rule val tmp = TemporaryFolder()
    private val wiki = WikiClient(Http.client())

    @Before fun onlyWhenAsked() = assumeTrue(System.getProperty("liveTests") == "true")

    /** Shared cloud IPs get rate limited by Wikimedia; that says nothing about the code, so skip. */
    private suspend fun <T> orSkipWhenRateLimited(block: suspend () -> T): T = try {
        block()
    } catch (e: com.tripnavigator.app.data.net.ApiException) {
        assumeTrue("Wikimedia rate limit (HTTP ${e.code}) from this network", e.code != 429 && e.code != 403)
        throw e
    }

    @Test fun clientParsesRealResponses(): Unit = runBlocking { orSkipWhenRateLimited { checkClient() } }

    private suspend fun checkClient() {
        val summary = wiki.summary("Belém Tower")!!
        assertTrue(summary.extract!!.isNotBlank())
        assertTrue(summary.lat != null && summary.pageUrl != null)
        val near = wiki.geosearch(38.6916, -9.2160, radiusM = 500)
        assertTrue(near.any { it.title == "Belém Tower" })
        assertTrue(wiki.search("Pena Palace Sintra").any { it.title == "Pena Palace" })
        assertTrue(wiki.intro("Belém Tower")!!.length > summary.extract!!.length / 2)
        val images = wiki.articleImages("Belém Tower")
        assertTrue(images.isNotEmpty())
        assertTrue(images.none { it.thumbUrl.endsWith(".svg") })
        assertTrue(wiki.nearbyPhotos(38.6916, -9.2160).isNotEmpty())
    }

    @Test fun templateTripWithoutGoogleKey() = runBlocking {
        val db = inMemoryDb()
        val text = templateText()
        val id = TripRepository(db, FakeQueue(), PhotoStore(tmp.root))
            .saveTrip(TripParser(ParserOptions(defaultYear = 2026)).parse(text), text, null)
        val http = Http.client()
        val result = Enricher(
            db, PlacesClient(http, null), RoutesClient(http, null), WikiClient(http), http, PhotoStore(tmp.root),
            ApiBudget(db.usage(), { 4000 }),
            settings = { AppSettings("", false, 4000, true) },
        ).enrich(id, force = false)
        println("Live enrichment: ${result.message()}")
        assumeTrue("Wikimedia rate limit from this network", !result.wikiThrottled)
        db.places().observeForTripOnce(id).forEach { println("  ${it.query} -> ${it.wikiTitle} (${it.lat}, ${it.lng})") }
        assertTrue(result.placesWithInfo >= result.placesTotal / 2)
        assertTrue(result.photos > 10)
        db.close()
    }
}

private suspend fun com.tripnavigator.app.data.db.PlaceDao.observeForTripOnce(id: Long) =
    observeForTrip(id).first()
