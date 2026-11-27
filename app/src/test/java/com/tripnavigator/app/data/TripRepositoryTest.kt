package com.tripnavigator.app.data

import com.tripnavigator.app.data.enrich.PhotoStore
import com.tripnavigator.parser.ParserOptions
import com.tripnavigator.parser.TripParser
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TripRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val db = inMemoryDb()
    private val queue = FakeQueue()
    private val repo by lazy { TripRepository(db, queue, PhotoStore(tmp.root)) }
    private val parser = TripParser(ParserOptions(defaultYear = 2026))

    @After fun close() = db.close()

    @Test fun savesTheTemplateAsDaysStopsAndSharedPlaces() = runTest {
        val text = templateText()
        val id = repo.saveTrip(parser.parse(text), text, "trip-template.md")

        val trip = db.trips().getTrip(id)!!
        assertEquals("Portugal Winter Trip", trip.title)
        assertEquals("2026-12-04", trip.startDate)
        assertEquals("2026-12-12", trip.endDate)
        assertEquals(9, db.trips().getDays(id).size) // 7 planned days + 2 travel days for flights
        val stops = db.trips().getStops(id)
        val keys = stops.mapNotNull { it.placeKey }.toSet()
        keys.forEach { assertTrue(db.places().get(it) != null) }
        assertEquals(listOf(id to false), queue.enqueued)
    }

    @Test fun editingATripReplacesItsItineraryAndDropsUnusedPlaces() = runTest {
        val text = templateText()
        val id = repo.saveTrip(parser.parse(text), text, "trip-template.md")
        val edited = text.replace("- Cabo da Roca\n", "")
        repo.saveTrip(parser.parse(edited), edited, null, existingId = id)

        assertEquals(1, db.trips().observeTripsOnce().size)
        val labels = db.trips().getStops(id).map { it.label }
        assertTrue("Cabo da Roca" !in labels)
        assertNull(db.places().get("cabo da roca|sintra"))
        assertEquals("trip-template.md", db.trips().getTrip(id)!!.sourceName)
    }

    @Test fun deletingATripRemovesItsPlaces() = runTest {
        val text = templateText()
        val id = repo.saveTrip(parser.parse(text), text, null)
        repo.deleteTrip(id)
        assertNull(db.trips().getTrip(id))
        assertNull(db.places().get("belém tower|lisbon"))
    }
}

private suspend fun com.tripnavigator.app.data.db.TripDao.observeTripsOnce() = observeTrips().first()
