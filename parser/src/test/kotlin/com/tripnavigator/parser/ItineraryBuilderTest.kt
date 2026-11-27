package com.tripnavigator.parser

import com.tripnavigator.parser.StopKind.FLIGHT_ARRIVAL
import com.tripnavigator.parser.StopKind.FLIGHT_DEPARTURE
import com.tripnavigator.parser.StopKind.HOTEL_END
import com.tripnavigator.parser.StopKind.HOTEL_START
import com.tripnavigator.parser.StopKind.NOTE
import com.tripnavigator.parser.StopKind.PLACE
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.time.LocalDate

class ItineraryBuilderTest {

    private val days = ItineraryBuilder.build(parser().parse(File(templatesDir(), "trip-template.md").readText()))

    private fun day(d: Int) = days.single { it.date == LocalDate.of(2026, 12, d) }

    @Test fun travelDaysAreAddedForFlightsOutsideThePlan() {
        assertEquals(9, days.size)
        assertEquals(LocalDate.of(2026, 12, 4), days.first().date)
        assertEquals(null, days.first().number)
        assertEquals(listOf(FLIGHT_DEPARTURE), days.first().stops.map { it.kind })
    }

    @Test fun arrivalDayStartsAtTheAirportAndEndsAtTheHotel() {
        val d = day(5)
        assertEquals(listOf(FLIGHT_ARRIVAL, PLACE, PLACE, PLACE, PLACE, NOTE, HOTEL_END), d.stops.map { it.kind })
        assertEquals("LIS airport", d.stops.first().query)
        assertEquals("Memmo Alfama, Travessa das Merceeiras 27, Lisbon", d.stops.last().query)
        // Airport → 4 places → hotel = 5 drives; the note is skipped.
        assertEquals(5, d.drivingLegs().size)
    }

    @Test fun untimedStopsStayInListedOrder() {
        val d = day(6)
        assertEquals(
            listOf("Memmo Alfama", "Pena Palace", "Quinta da Regaleira", "Cabo da Roca", "Dinner", "Memmo Alfama"),
            d.stops.map { it.label },
        )
        assertEquals(HOTEL_START, d.stops.first().kind)
    }

    @Test fun hotelChangeDay() {
        val d = day(9)
        assertEquals("Memmo Alfama", d.stops.first().label)
        assertEquals("The Yeatman", d.stops.last().label)
    }

    @Test fun departureDayHasNoDriveBetweenFlights() {
        val d = day(12)
        assertEquals(
            listOf(HOTEL_START, FLIGHT_DEPARTURE, FLIGHT_ARRIVAL, FLIGHT_DEPARTURE, FLIGHT_ARRIVAL),
            d.stops.map { it.kind },
        )
        // Only hotel → Porto airport needs a drive: LIS arrive → LIS depart is the same airport.
        val legs = d.drivingLegs().map { (a, b) -> d.stops[a].query to d.stops[b].query }
        assertEquals(listOf("The Yeatman, Rua do Choupelo 88, Vila Nova de Gaia" to "OPO airport"), legs)
    }
}
