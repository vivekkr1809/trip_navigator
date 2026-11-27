package com.tripnavigator.parser

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime

/** A date that may be missing its year ("Dec 12"). */
data class PartialDate(val year: Int?, val month: Int, val day: Int, val ambiguous: Boolean = false)

data class Span<T>(val value: T, val range: IntRange)

/** A time as written, keeping whether am/pm was given so ranges like "1–3pm" can be completed. */
data class TimeMatch(val hour: Int, val minute: Int, val meridiem: Char?) {
    fun toLocalTime(): LocalTime = LocalTime.of(hour24(), minute)

    fun hour24(): Int = when (meridiem) {
        'a' -> if (hour == 12) 0 else hour
        'p' -> if (hour < 12) hour + 12 else hour
        else -> hour
    }
}

data class LeadingTime(val start: LocalTime, val end: LocalTime?, val rest: String)

/**
 * Regex-based recognisers for the date and time formats people actually write in trip plans.
 * Everything is English-only for now.
 */
object DateTimeRules {

    private const val MONTH =
        "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|" +
            "sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"

    private const val WEEKDAY =
        "mon(?:day)?|tue(?:s(?:day)?)?|wed(?:nesday)?|thu(?:r(?:s(?:day)?)?)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?"

    private val isoDate = Regex("""(?<!\d)(\d{4})[-/](\d{1,2})[-/](\d{1,2})(?!\d)""")
    private val numericDate = Regex("""(?<![\d:.])(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4}|\d{2})(?![\d:])""")
    private val slashDateNoYear = Regex("""(?<![\d/:.])(\d{1,2})/(\d{1,2})(?![\d/:])""")
    private val dayMonth = Regex(
        """(?<!\d)(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?($MONTH)\b\.?(?:,?\s+(\d{4}))?(?![\d:])""",
        RegexOption.IGNORE_CASE,
    )
    private val monthDay = Regex(
        """\b($MONTH)\b\.?\s+(\d{1,2})(?:st|nd|rd|th)?(?![\d.h]|:\d)(?:,?\s+(\d{4})(?!\d))?""",
        RegexOption.IGNORE_CASE,
    )
    private val monthDayRange = Regex(
        """\b($MONTH)\b\.?\s+(\d{1,2})(?:st|nd|rd|th)?\s*(?:-|–|—|to)\s*(\d{1,2})(?:st|nd|rd|th)?(?![\d:])(?:,?\s+(\d{4})(?!\d))?""",
        RegexOption.IGNORE_CASE,
    )
    private val dayRangeMonth = Regex(
        """(?<![\d:.])(\d{1,2})(?:st|nd|rd|th)?\s*(?:-|–|—|to)\s*(\d{1,2})(?:st|nd|rd|th)?\s+($MONTH)\b\.?(?:,?\s+(\d{4})(?!\d))?""",
        RegexOption.IGNORE_CASE,
    )
    val weekdayWord = Regex("""\b(?:$WEEKDAY)\b\.?,?""", RegexOption.IGNORE_CASE)

    /** One time: "09:00", "9.30", "14h30", "14h", "9am", "9:30 p.m.". */
    private const val TIME =
        """(?:(\d{1,2})[:.h](\d{2})(?:\s*([apAP])\.?\s?[mM]\b\.?)?|(\d{1,2})\s*([apAP])\.?\s?[mM]\b\.?|(\d{1,2})[hH](?![a-zA-Z\d]))"""
    private val anyTime = Regex("""(?<![\d:.])$TIME(?![\d:])""")
    private val leadingRange = Regex(
        """^\s*$TIME(?:\s*(?:-|–|—|to|until)\s*$TIME)?(?![\d:])\s*(?:[-–—:·|,.)]\s*)?(.*)$""",
        RegexOption.IGNORE_CASE,
    )

    /** "1-3pm Beach": a bare start hour is only a time when a range end follows. */
    private val bareStartRange = Regex(
        """^\s*(\d{1,2})\s*(?:-|–|—|to)\s*$TIME(?![\d:])\s*(?:[-–—:·|,.)]\s*)?(.*)$""",
        RegexOption.IGNORE_CASE,
    )

    fun monthNumber(name: String): Int {
        val key = name.lowercase().take(3)
        return listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
            .indexOf(key) + 1
    }

    /** All dates in [text], non-overlapping, in order of appearance. */
    fun findDates(text: String, dayFirst: Boolean = true): List<Span<PartialDate>> {
        val found = mutableListOf<Span<PartialDate>>()

        isoDate.findAll(text).forEach { m ->
            valid(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
                ?.let { found += Span(it, m.range) }
        }
        numericDate.findAll(text).forEach { m ->
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].toInt()
            var y = m.groupValues[3].toInt()
            if (y < 100) y += 2000
            numeric(a, b, y, dayFirst)?.let { found += Span(it, m.range) }
        }
        slashDateNoYear.findAll(text).forEach { m ->
            numeric(m.groupValues[1].toInt(), m.groupValues[2].toInt(), null, dayFirst)
                ?.let { found += Span(it, m.range) }
        }
        dayMonth.findAll(text).forEach { m ->
            val year = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()
            valid(year, monthNumber(m.groupValues[2]), m.groupValues[1].toInt())
                ?.let { found += Span(it, m.range) }
        }
        monthDay.findAll(text).forEach { m ->
            val year = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()
            valid(year, monthNumber(m.groupValues[1]), m.groupValues[2].toInt())
                ?.let { found += Span(it, m.range) }
        }
        return nonOverlapping(found)
    }

    /** A day range within one month, e.g. "Dec 5–9" or "5-9 December 2026". */
    fun findDayRange(text: String): Span<Pair<PartialDate, PartialDate>>? {
        monthDayRange.find(text)?.let { m ->
            val month = monthNumber(m.groupValues[1])
            val year = m.groupValues[4].takeIf { it.isNotEmpty() }?.toInt()
            val a = valid(year, month, m.groupValues[2].toInt())
            val b = valid(year, month, m.groupValues[3].toInt())
            if (a != null && b != null) return Span(a to b, m.range)
        }
        dayRangeMonth.find(text)?.let { m ->
            val month = monthNumber(m.groupValues[3])
            val year = m.groupValues[4].takeIf { it.isNotEmpty() }?.toInt()
            val a = valid(year, month, m.groupValues[1].toInt())
            val b = valid(year, month, m.groupValues[2].toInt())
            if (a != null && b != null) return Span(a to b, m.range)
        }
        return null
    }

    /** All times in [text]. Call on text whose dates were already masked with [mask]. */
    fun findTimes(text: String): List<Span<TimeMatch>> =
        anyTime.findAll(text).mapNotNull { m -> timeAt(m.groups, 1)?.let { Span(it, m.range) } }.toList()

    /** A time or time range at the start of [text], e.g. "10:30–12:00 Jerónimos Monastery". */
    fun leadingTime(text: String): LeadingTime? {
        bareStartRange.matchEntire(text)?.let { m ->
            val end = timeAt(m.groups, 2) ?: return@let
            val startHour = m.groupValues[1].toInt()
            val start = TimeMatch(startHour, 0, end.meridiem.takeIf { startHour <= end.hour })
            if (start.isValidTime()) return LeadingTime(start.toLocalTime(), end.toLocalTime(), m.groupValues[8].trim())
        }
        val m = leadingRange.matchEntire(text) ?: return null
        val start = timeAt(m.groups, 1) ?: return null
        var end = timeAt(m.groups, 7)
        var startResolved = start
        if (end != null && start.meridiem == null && end.meridiem != null && start.hour <= end.hour) {
            startResolved = start.copy(meridiem = end.meridiem)
        }
        val rest = m.groupValues[13].trim()
        // Every TIME alternative needs minutes, am/pm or "h", so "9 Rua Augusta" never matches.
        if (end != null && !end.isValidTime()) end = null
        if (!startResolved.isValidTime()) return null
        return LeadingTime(startResolved.toLocalTime(), end?.toLocalTime(), rest)
    }

    /** Replace the given ranges with spaces so later regexes don't see them. */
    fun mask(text: String, ranges: List<IntRange>): String {
        val chars = text.toCharArray()
        ranges.forEach { r -> for (i in r) if (i in chars.indices) chars[i] = ' ' }
        return String(chars)
    }

    private fun TimeMatch.isValidTime(): Boolean =
        minute in 0..59 && if (meridiem != null) hour in 1..12 else hour in 0..23

    /** Reads the six TIME groups starting at [first]. */
    private fun timeAt(groups: MatchGroupCollection, first: Int): TimeMatch? {
        fun g(i: Int) = groups[first + i]?.value
        val t = when {
            g(0) != null -> TimeMatch(g(0)!!.toInt(), g(1)!!.toInt(), g(2)?.lowercase()?.first())
            g(3) != null -> TimeMatch(g(3)!!.toInt(), 0, g(4)!!.lowercase().first())
            g(5) != null -> TimeMatch(g(5)!!.toInt(), 0, null)
            else -> return null
        }
        return t.takeIf { it.isValidTime() }
    }

    private fun numeric(a: Int, b: Int, year: Int?, dayFirst: Boolean): PartialDate? = when {
        a > 12 -> valid(year, b, a)
        b > 12 -> valid(year, a, b)
        a == b -> valid(year, a, b)
        dayFirst -> valid(year, b, a)?.copy(ambiguous = true)
        else -> valid(year, a, b)?.copy(ambiguous = true)
    }

    private fun valid(year: Int?, month: Int, day: Int): PartialDate? {
        if (month !in 1..12 || day !in 1..31) return null
        return try {
            LocalDate.of(year ?: 2024, month, day) // 2024 is a leap year, so Feb 29 is accepted
            PartialDate(year, month, day)
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun <T> nonOverlapping(spans: List<Span<T>>): List<Span<T>> {
        val sorted = spans.sortedWith(compareBy<Span<T>> { it.range.first }.thenByDescending { it.range.last })
        val result = mutableListOf<Span<T>>()
        for (s in sorted) {
            if (result.none { it.range.first <= s.range.last && s.range.first <= it.range.last }) result += s
        }
        return result
    }
}

/**
 * Fills in missing years in document order: a date without a year takes the year of the
 * previous date, and rolls into the next year when it would otherwise jump far backwards
 * (a "Jan 2" after a "Dec 30").
 */
class YearResolver(referenceYear: Int) {
    private var year = referenceYear
    private var last: LocalDate? = null

    fun resolve(p: PartialDate): LocalDate? {
        val resolved = try {
            if (p.year != null) {
                LocalDate.of(p.year, p.month, p.day)
            } else {
                var candidate = LocalDate.of(year, p.month, p.day)
                val prev = last
                if (prev != null && candidate.isBefore(prev.minusDays(60))) candidate = candidate.plusYears(1)
                candidate
            }
        } catch (_: DateTimeException) {
            return null
        }
        year = resolved.year
        last = resolved
        return resolved
    }
}
