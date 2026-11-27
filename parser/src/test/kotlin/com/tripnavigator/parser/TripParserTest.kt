package com.tripnavigator.parser

import com.tripnavigator.parser.model.ParsedNote
import com.tripnavigator.parser.model.ParsedPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class TripParserTest {

    @Test fun freeFormTextPlan() {
        val trip = parser().parse(
            """
            Japan spring trip
            Flight NH 9 LAX to NRT Mar 28 11:30, arrives Mar 29 15:25

            Stay at Hotel Gracery Shinjuku, Kabukicho 1-19-1, Shinjuku, Mar 29 to Apr 2

            March 30 - Tokyo
            9am Senso-ji
            Lunch at Tsukiji Outer Market
            2pm-5pm teamLab Planets
            Shibuya Crossing
            Buy a Suica card at the station before going anywhere.

            March 31 - Hakone day trip
            08:15 Odawara Castle (Odawara)
            Lake Ashi
            """.trimIndent(),
        )
        assertEquals("Japan spring trip", trip.title)

        val f = trip.flights.single()
        assertEquals("NH 9", f.flightNumber)
        assertEquals("LAX", f.from)
        assertEquals("NRT", f.to)
        assertEquals(LocalDate.of(2026, 3, 28), f.departDate)
        assertEquals(LocalTime.of(11, 30), f.departTime)
        assertEquals(LocalDate.of(2026, 3, 29), f.arriveDate)
        assertEquals(LocalTime.of(15, 25), f.arriveTime)

        val h = trip.hotels.single()
        assertEquals("Hotel Gracery Shinjuku", h.name)
        assertEquals("Kabukicho 1-19-1, Shinjuku", h.address)
        assertEquals(LocalDate.of(2026, 3, 29), h.checkIn)
        assertEquals(LocalDate.of(2026, 4, 2), h.checkOut)

        assertEquals(2, trip.days.size)
        val d1 = trip.days[0]
        assertEquals(LocalDate.of(2026, 3, 30), d1.date)
        assertEquals("Tokyo", d1.city)
        val places = d1.items.filterIsInstance<ParsedPlace>()
        assertEquals(listOf("Senso-ji", "Tsukiji Outer Market", "teamLab Planets", "Shibuya Crossing"), places.map { it.query })
        assertEquals("Lunch", places[1].label)
        assertEquals(LocalTime.of(14, 0), places[2].start)
        assertEquals(LocalTime.of(17, 0), places[2].end)
        assertEquals("Tokyo", places[0].cityHint)
        // The long sentence is kept, as a note, with a hint.
        assertTrue(d1.items.filterIsInstance<ParsedNote>().single().text.startsWith("Buy a Suica card"))

        val d2 = trip.days[1]
        assertEquals("Hakone day trip", d2.title)
        val castle = d2.items.filterIsInstance<ParsedPlace>().first()
        assertEquals("Odawara Castle", castle.query)
        assertEquals("Odawara", castle.cityHint)

        // Guesses are reported, never silently dropped.
        assertTrue(trip.issues.isNotEmpty())
        assertTrue(trip.issues.all { it.hint.isNotBlank() })
    }

    @Test fun markdownPlanWithDayNumbersOnly() {
        val trip = parser().parse(
            """
            # Rome long weekend
            ## Day 1 – 2026-05-01 – Rome
            - Colosseum
            ## Day 2 – Rome
            - Vatican Museums
            ## Day 3
            - Trastevere
            """.trimIndent(),
        )
        assertEquals(
            listOf(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 2), LocalDate.of(2026, 5, 3)),
            trip.days.map { it.date },
        )
        assertEquals(2, trip.issues.count { it.message.startsWith("No date found") })
    }

    @Test fun nothingIsLost() {
        val text = """
            # Trip
            ## Day 1 – 2026-07-01 – Paris
            - 09:00 Louvre
            Pick up the museum pass from the front desk and remember to bring the printed booking confirmation.
            - Note: closed on Tuesdays
            10:00 Check out
        """.trimIndent()
        val day = parser().parse(text).days.single()
        assertEquals(4, day.items.size)
        assertEquals(1, day.items.filterIsInstance<ParsedPlace>().size)
        val timedNote = day.items.filterIsInstance<ParsedNote>().last()
        assertEquals("Check out", timedNote.text)
        assertEquals(LocalTime.of(10, 0), timedNote.time)
    }

    @Test fun hotelVariants() {
        val trip = parser().parse(
            """
            # Trip
            ## Hotels
            Hotel Avenida Palace | Rua 1º de Dezembro 123, Lisbon | Dec 5–9
            - Hotel: Casa do Conto · Rua da Boavista 703, Porto · check-in 2026-12-09 15:00 · 3 nights
            """.trimIndent(),
        )
        val (a, b) = trip.hotels
        assertEquals("Hotel Avenida Palace", a.name)
        assertEquals("Rua 1º de Dezembro 123, Lisbon", a.address)
        assertEquals(LocalDate.of(2026, 12, 5), a.checkIn)
        assertEquals(LocalDate.of(2026, 12, 9), a.checkOut)
        assertEquals("Casa do Conto", b.name)
        assertEquals(LocalTime.of(15, 0), b.checkInTime)
        assertEquals(LocalDate.of(2026, 12, 12), b.checkOut)
        assertEquals(1f, b.confidence)
    }

    @Test fun flightInsideADayUsesTheDayDate() {
        val trip = parser().parse(
            """
            # Trip
            ## Day 1 – 2026-06-10 – Madrid
            - 07:00 Flight: IB 3166 · MAD → BCN
            """.trimIndent(),
        )
        // "07:00 Flight: …" — the time is part of the flight line, and the date comes from the day.
        val f = trip.flights.singleOrNull() ?: error("flight not detected: ${trip.days.single().items}")
        assertEquals(LocalDate.of(2026, 6, 10), f.departDate)
    }
}
