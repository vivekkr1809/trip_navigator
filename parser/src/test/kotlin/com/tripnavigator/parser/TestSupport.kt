package com.tripnavigator.parser

import com.tripnavigator.parser.model.ParsedFlight
import com.tripnavigator.parser.model.ParsedHotel
import com.tripnavigator.parser.model.ParsedItem
import com.tripnavigator.parser.model.ParsedNote
import com.tripnavigator.parser.model.ParsedPlace
import com.tripnavigator.parser.model.ParsedTrip
import com.tripnavigator.parser.model.SourceLine
import java.io.File

private val NO_SOURCE = SourceLine(0, "")

/** The trip with source lines blanked, so plans parsed from different formats can be compared. */
fun ParsedTrip.withoutSources(): ParsedTrip = copy(
    flights = flights.map { it.copy(source = NO_SOURCE) },
    hotels = hotels.map { it.copy(source = NO_SOURCE) },
    days = days.map { d -> d.copy(source = NO_SOURCE, items = d.items.map { it.withoutSource() }) },
    issues = emptyList(),
)

private fun ParsedItem.withoutSource(): ParsedItem = when (this) {
    is ParsedPlace -> copy(source = NO_SOURCE)
    is ParsedFlight -> copy(source = NO_SOURCE)
    is ParsedHotel -> copy(source = NO_SOURCE)
    is ParsedNote -> copy(source = NO_SOURCE)
}

fun templatesDir(): File = File(
    System.getProperty("templatesDir") ?: error("templatesDir system property not set (run through Gradle)"),
)

fun parser() = TripParser(ParserOptions(defaultYear = 2026))
