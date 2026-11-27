package com.tripnavigator.parser.model

import java.time.LocalDate
import java.time.LocalTime

/** A line of the (Markdown-normalised) plan text, 1-based. */
data class SourceLine(val number: Int, val text: String)

/** Something the parser could not understand with full confidence, with a hint on how to fix it. */
data class ParseIssue(val line: SourceLine, val message: String, val hint: String)

data class ParsedTrip(
    val title: String,
    /** Free-form trip-level lines such as "Travelers: 2". */
    val notes: List<String>,
    val flights: List<ParsedFlight>,
    val hotels: List<ParsedHotel>,
    val days: List<ParsedDay>,
    val issues: List<ParseIssue>,
) {
    /** Every item the parser produced, for confidence checks. */
    val allItems: List<ParsedItem>
        get() = flights + hotels + days.flatMap { it.items }
}

data class ParsedDay(
    /** "Day N" number if written, otherwise the position in the plan (1-based). */
    val number: Int,
    val date: LocalDate?,
    val city: String?,
    val title: String,
    val items: List<ParsedItem>,
    val source: SourceLine,
)

sealed interface ParsedItem {
    val source: SourceLine
    /** 1.0 when the line followed the template exactly; lower when the parser had to guess. */
    val confidence: Float
}

data class ParsedPlace(
    /** What the user sees, e.g. "Lunch" in "Lunch @ Pastéis de Belém". */
    val label: String,
    /** What is looked up on the map, e.g. "Pastéis de Belém". */
    val query: String,
    val cityHint: String?,
    val start: LocalTime?,
    val end: LocalTime?,
    override val source: SourceLine,
    override val confidence: Float = 1f,
) : ParsedItem

data class ParsedFlight(
    val flightNumber: String?,
    val from: String?,
    val to: String?,
    val departDate: LocalDate?,
    val departTime: LocalTime?,
    val arriveDate: LocalDate?,
    val arriveTime: LocalTime?,
    override val source: SourceLine,
    override val confidence: Float = 1f,
) : ParsedItem

data class ParsedHotel(
    val name: String,
    val address: String?,
    val checkIn: LocalDate?,
    val checkOut: LocalDate?,
    val checkInTime: LocalTime?,
    val checkOutTime: LocalTime?,
    override val source: SourceLine,
    override val confidence: Float = 1f,
) : ParsedItem

data class ParsedNote(
    val text: String,
    val time: LocalTime? = null,
    override val source: SourceLine,
    override val confidence: Float = 1f,
) : ParsedItem
