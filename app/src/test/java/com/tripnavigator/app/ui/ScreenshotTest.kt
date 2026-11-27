package com.tripnavigator.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.tripnavigator.app.AppContainer
import com.tripnavigator.app.TripNavigatorApp
import com.tripnavigator.app.data.ApiBudget
import com.tripnavigator.app.data.ApiSku
import com.tripnavigator.app.data.db.EnrichStatus
import com.tripnavigator.app.data.db.LegEntity
import com.tripnavigator.app.data.db.LookupStatus
import com.tripnavigator.app.data.db.PhotoEntity
import com.tripnavigator.app.data.enrich.Enricher
import com.tripnavigator.app.data.net.PlacesClient
import com.tripnavigator.app.data.net.RoutesClient
import com.tripnavigator.app.data.net.WikiClient
import com.tripnavigator.app.data.settings.AppSettings
import com.tripnavigator.app.importer.PendingPlan
import com.tripnavigator.app.ui.day.DayScreen
import com.tripnavigator.app.ui.place.PlaceScreen
import com.tripnavigator.app.ui.review.ReviewScreen
import com.tripnavigator.app.ui.settings.SettingsScreen
import com.tripnavigator.app.ui.theme.TripNavigatorTheme
import com.tripnavigator.app.ui.trip.TripScreen
import com.tripnavigator.app.ui.trips.TripsScreen
import com.tripnavigator.parser.Legs
import com.tripnavigator.parser.ParserOptions
import com.tripnavigator.parser.StopKind
import com.tripnavigator.parser.TripParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * Renders each screen with a saved trip and writes PNGs to app/build/screenshots, to check the
 * UI without a device. With -PliveTests the trip is enriched from real Wikipedia data
 * (photos, facts); otherwise with generated placeholders.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h1100dp-xhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var container: AppContainer
    private var tripId = 0L
    private val outDir = File(System.getProperty("screenshotDir") ?: "build/screenshots").apply { mkdirs() }

    @Before fun seed() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<TripNavigatorApp>()
        runCatching { WorkManagerTestInitHelper.initializeTestWorkManager(app) }
        container = app.container
        val text = File(System.getProperty("templatesDir"), "trip-template.md").readText()
        tripId = container.repository.saveTrip(TripParser(ParserOptions(defaultYear = 2026)).parse(text), text, "trip-template.md")
        WorkManager.getInstance(app).cancelAllWork()

        val live = System.getProperty("liveTests") == "true" && enrichFromWikipedia()
        if (!live) fakeEnrichment()
        fakeLegs()
        val budget = ApiBudget(container.db.usage(), { 4000 })
        repeat(41) { budget.tryAcquire(ApiSku.PLACES_TEXT_SEARCH) }
        repeat(38) { budget.tryAcquire(ApiSku.ROUTES_COMPUTE) }
        container.db.trips().setEnrichStatus(
            tripId, EnrichStatus.DONE.name, "Found 30 of 30 places · 72 photos · 38 of 38 drive times", System.currentTimeMillis(),
        )
    }

    /** Returns false when Wikipedia rate-limited us, so placeholders are used instead. */
    private suspend fun enrichFromWikipedia(): Boolean {
        val http = container.http
        return Enricher(
            container.db, PlacesClient(http, null), RoutesClient(http, null), WikiClient(http), http,
            container.photoStore, container.budget, settings = { AppSettings("", false, 4000, true) },
        ).enrich(tripId, force = false).let { !it.wikiThrottled && it.photos > 0 }
    }

    private suspend fun fakeEnrichment() {
        val places = container.db.places()
        places.observeForTrip(tripId).first().forEachIndexed { i, p ->
            val h = abs(p.key.hashCode())
            places.update(
                p.copy(
                    status = LookupStatus.FOUND.name, name = p.query.substringBefore(","), address = p.query,
                    lat = 38.7 + (h % 100) / 1000.0, lng = -9.2 + (h % 77) / 1000.0,
                    wikiStatus = LookupStatus.FOUND.name, wikiTitle = p.query, description = "Landmark in Portugal",
                    summary = "${p.query} is one of the best-known sights of the region, visited by millions every year.",
                    funFacts = "It took more than 50 years to build.\nIt survived the great earthquake of 1755.",
                    wikiFetchedAt = 1,
                ),
            )
            val dir = container.photoStore.dirFor(p.key)
            container.photoStore.write("$dir/0.png", placeholderPhoto(i, p.query))
            places.insertPhotos(listOf(PhotoEntity(placeKey = p.key, position = 0, localPath = "$dir/0.png", sourceUrl = "x", pageUrl = null, author = "Jane Doe", license = "CC BY-SA 4.0")))
        }
    }

    private suspend fun fakeLegs() {
        val stops = container.db.trips().getStops(tripId)
        stops.groupBy { it.dayId }.values.forEach { day ->
            Legs.drivingPairs(day, { StopKind.valueOf(it.kind) }, { it.placeKey }).forEach { (a, b) ->
                val h = abs((day[a].placeKey + day[b].placeKey).hashCode())
                container.db.places().upsertLeg(
                    LegEntity(day[a].placeKey!!, day[b].placeKey!!, "DRIVE", 300L + h % 3000, 2_000L + h % 40_000, Enricher.LEG_OK, 1),
                )
            }
        }
    }

    private fun placeholderPhoto(i: Int, label: String): ByteArray {
        val bmp = Bitmap.createBitmap(800, 500, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val colors = intArrayOf(0xFF26A69A.toInt(), 0xFF5C6BC0.toInt(), 0xFFFFA726.toInt(), 0xFFEC407A.toInt())
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 800f, 500f, colors[i % 4], colors[(i + 1) % 4], Shader.TileMode.CLAMP) })
        c.drawText(label, 40f, 460f, Paint().apply { color = Color.WHITE; textSize = 42f; isAntiAlias = true })
        return java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        compose.setContent { TripNavigatorTheme { content() } }
        // Let Room flows emit and Coil decode the local photos before capturing.
        repeat(6) {
            compose.waitForIdle()
            Thread.sleep(400)
        }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(outDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun day(n: Int) = runBlocking { container.db.trips().getDays(tripId).first { it.number == n }.id }

    @Test fun tripsList() = shoot("1-trips") { TripsScreen(onOpenTrip = {}, onReview = {}, onSettings = {}) }

    @Test fun tripOverview() = shoot("2-trip") { TripScreen(tripId, onBack = {}, onOpenDay = {}, onEditPlan = {}) }

    @Test fun dayOne() {
        val dayId = day(1)
        shoot("3-day1") { DayScreen(tripId, dayId, onBack = {}, onOpenDay = {}, onOpenStop = {}) }
    }

    @Test fun dayTwo() {
        val dayId = day(2)
        shoot("4-day2") { DayScreen(tripId, dayId, onBack = {}, onOpenDay = {}, onOpenStop = {}) }
    }

    @Test fun placeDetail() {
        val stopId = runBlocking { container.db.trips().getStops(tripId).first { it.label == "Belém Tower" }.id }
        shoot("5-place") { PlaceScreen(tripId, stopId, onBack = {}) }
    }

    @Test fun reviewImport() {
        val text = File(System.getProperty("templatesDir"), "trip-template.md").readText()
            .replace("- Cabo da Roca", "Cabo da Roca\nPick up the car keys at the front desk and check the tyres before leaving.")
        container.importSession.start(PendingPlan(text, "my-trip.md"))
        shoot("6-review") { ReviewScreen(onBack = {}, onSaved = {}) }
    }

    @Test fun settings() = shoot("7-settings") { SettingsScreen(onBack = {}) }
}
