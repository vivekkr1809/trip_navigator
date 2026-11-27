package com.tripnavigator.parser

import com.tripnavigator.parser.model.ParsedHotel
import com.tripnavigator.parser.model.ParsedNote
import com.tripnavigator.parser.model.ParsedPlace
import com.tripnavigator.parser.model.ParsedTrip
import com.tripnavigator.parser.model.SourceLine
import java.time.LocalDate
import java.time.LocalTime

enum class StopKind { HOTEL_START, HOTEL_END, FLIGHT_DEPARTURE, FLIGHT_ARRIVAL, PLACE, NOTE }

data class Stop(
    val kind: StopKind,
    val label: String,
    /** Text to look up on the map; null for notes. */
    val query: String?,
    val cityHint: String?,
    val time: LocalTime?,
    val endTime: LocalTime?,
    /** Extra line shown under the label, e.g. "TP 204 · JFK → LIS". */
    val detail: String?,
    val source: SourceLine?,
) {
    val navigable: Boolean get() = query != null
}

data class ItineraryDay(
    /** The "Day N" the user wrote; null for a travel day the app added for a flight. */
    val number: Int?,
    val date: LocalDate?,
    val title: String,
    val city: String?,
    val stops: List<Stop>,
) {
    /**
     * Pairs of stop indexes that need a drive: consecutive navigable stops, skipping the flight
     * itself and stops at the same place (arriving at and departing from one airport).
     */
    fun drivingLegs(): List<Pair<Int, Int>> = Legs.drivingPairs(stops, { it.kind }, { it.query })
}

object Legs {
    /**
     * Indexes of consecutive navigable items that need a drive between them. Skips notes (no query),
     * the flight itself (departure → arrival) and two stops at the same place.
     */
    fun <T> drivingPairs(items: List<T>, kind: (T) -> StopKind, query: (T) -> String?): List<Pair<Int, Int>> {
        val nav = items.indices.filter { query(items[it]) != null }
        return nav.zipWithNext().filter { (a, b) ->
            !(kind(items[a]) == StopKind.FLIGHT_DEPARTURE && kind(items[b]) == StopKind.FLIGHT_ARRIVAL) &&
                !query(items[a]).equals(query(items[b]), ignoreCase = true)
        }
    }
}

/** Turns a [ParsedTrip] into an ordered list of stops for each day. */
object ItineraryBuilder {

    fun build(trip: ParsedTrip): List<ItineraryDay> {
        val days = trip.days.map { d ->
            buildDay(d.number, d.date, d.title, d.city, d.items.filterIsInstance<ParsedPlace>(),
                d.items.filterIsInstance<ParsedNote>(), trip)
        }.toMutableList()

        // Add a travel day for each flight date that no day in the plan covers.
        if (days.all { it.date != null }) {
            val covered = days.mapNotNull { it.date }.toSet()
            val flightDates = trip.flights.flatMap { listOfNotNull(it.departDate, it.arriveDate) }.toSortedSet()
            for (date in flightDates - covered) {
                days += buildDay(null, date, "Travel day", null, emptyList(), emptyList(), trip)
            }
            days.sortBy { it.date }
        }
        return days
    }

    private fun buildDay(
        number: Int?, date: LocalDate?, title: String, city: String?,
        places: List<ParsedPlace>, notes: List<ParsedNote>, trip: ParsedTrip,
    ): ItineraryDay {
        // Keep the user's order; an untimed item sorts right after the timed item before it.
        data class Entry(val line: Int, val time: LocalTime?, val stop: Stop)

        val entries = mutableListOf<Entry>()
        places.forEach {
            entries += Entry(
                it.source.number, it.start,
                Stop(StopKind.PLACE, it.label, it.query, it.cityHint, it.start, it.end, null, it.source),
            )
        }
        notes.forEach {
            entries += Entry(it.source.number, it.time, Stop(StopKind.NOTE, it.text, null, null, it.time, null, null, it.source))
        }
        entries.sortBy { it.line }

        var carry: LocalTime = LocalTime.MIN
        val keyed = entries.map { e ->
            val key = e.time ?: carry
            if (e.time != null) carry = e.time
            key to e.stop
        }.toMutableList()

        if (date != null) {
            for (f in trip.flights) {
                val label = listOfNotNull(f.from, f.to).joinToString(" → ").ifEmpty { "Flight" }
                val detail = listOfNotNull(f.flightNumber, label).joinToString(" · ")
                if (f.departDate == date && f.from != null) {
                    keyed += (f.departTime ?: LocalTime.MIN) to Stop(
                        StopKind.FLIGHT_DEPARTURE, "Depart ${f.from}", airportQuery(f.from), null,
                        f.departTime, null, detail, f.source,
                    )
                }
                if (f.arriveDate == date && f.to != null) {
                    keyed += (f.arriveTime ?: LocalTime.MAX) to Stop(
                        StopKind.FLIGHT_ARRIVAL, "Arrive ${f.to}", airportQuery(f.to), null,
                        f.arriveTime, null, detail, f.source,
                    )
                }
            }
        }
        // Stable sort keeps document order for equal times; a departure sorts before its arrival.
        val ordered = keyed.withIndex()
            .sortedWith(compareBy({ it.value.first }, { it.index }))
            .map { it.value.second }

        val stops = mutableListOf<Stop>()
        if (date != null) {
            morningHotel(trip.hotels, date)?.let { stops += hotelStop(it, StopKind.HOTEL_START, date) }
        }
        stops += ordered
        if (date != null) {
            eveningHotel(trip.hotels, date)?.let { stops += hotelStop(it, StopKind.HOTEL_END, date) }
        }
        return ItineraryDay(number, date, title, city, stops)
    }

    fun airportQuery(code: String) = "$code airport"

    fun hotelQuery(h: ParsedHotel) = listOfNotNull(h.name, h.address).joinToString(", ")

    /** The hotel slept in the night before [date]. */
    fun morningHotel(hotels: List<ParsedHotel>, date: LocalDate): ParsedHotel? = hotels.firstOrNull { h ->
        val inDate = h.checkIn ?: return@firstOrNull false
        inDate.isBefore(date) && (h.checkOut?.let { !it.isBefore(date) } ?: nextCheckIn(hotels, h)?.let { !it.isBefore(date) } ?: false)
    }

    /** The hotel slept in on the night of [date]. */
    fun eveningHotel(hotels: List<ParsedHotel>, date: LocalDate): ParsedHotel? = hotels.firstOrNull { h ->
        val inDate = h.checkIn ?: return@firstOrNull false
        !inDate.isAfter(date) && (h.checkOut?.isAfter(date) ?: nextCheckIn(hotels, h)?.isAfter(date) ?: (inDate == date))
    }

    private fun nextCheckIn(hotels: List<ParsedHotel>, h: ParsedHotel): LocalDate? =
        hotels.mapNotNull { it.checkIn }.filter { h.checkIn != null && it.isAfter(h.checkIn) }.minOrNull()

    private fun hotelStop(h: ParsedHotel, kind: StopKind, date: LocalDate) = Stop(
        kind = kind,
        label = h.name,
        query = hotelQuery(h),
        cityHint = null,
        time = when {
            kind == StopKind.HOTEL_END && h.checkIn == date -> h.checkInTime
            kind == StopKind.HOTEL_START && h.checkOut == date -> h.checkOutTime
            else -> null
        },
        endTime = null,
        detail = h.address,
        source = h.source,
    )
}
