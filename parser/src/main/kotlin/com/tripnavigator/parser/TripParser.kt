package com.tripnavigator.parser

import com.tripnavigator.parser.model.ParseIssue
import com.tripnavigator.parser.model.ParsedDay
import com.tripnavigator.parser.model.ParsedFlight
import com.tripnavigator.parser.model.ParsedHotel
import com.tripnavigator.parser.model.ParsedItem
import com.tripnavigator.parser.model.ParsedNote
import com.tripnavigator.parser.model.ParsedPlace
import com.tripnavigator.parser.model.ParsedTrip
import com.tripnavigator.parser.model.SourceLine
import java.time.LocalDate
import java.time.LocalTime

data class ParserOptions(
    /** Year used when no date in the plan has one. */
    val defaultYear: Int = LocalDate.now().year,
    /** How to read an ambiguous date like 05/06: true = 5 June, false = May 6. */
    val dayFirst: Boolean = true,
    val fallbackTitle: String = "My Trip",
)

/**
 * Rule-based, offline parser for free-form trip plans. Input is plain text or Markdown
 * (DOCX is converted to Markdown first by [com.tripnavigator.parser.extract.PlanExtractor]).
 *
 * Nothing is dropped: a line that isn't recognised as a day, flight, hotel or place is kept
 * as a note, and anything the parser had to guess is reported in [ParsedTrip.issues].
 */
class TripParser(private val options: ParserOptions = ParserOptions()) {

    fun parse(text: String): ParsedTrip = Run(options).parse(text)

    private enum class Section { NONE, FLIGHTS, HOTELS, NOTES, DAY }

    private class Line(val source: SourceLine, val heading: Int, val bullet: Boolean, val text: String)

    private class DayBuilder(
        val number: Int,
        val explicitNumber: Boolean,
        var date: LocalDate?,
        val city: String?,
        val title: String,
        val source: SourceLine,
    ) {
        val items = mutableListOf<ParsedItem>()
    }

    private class Run(private val options: ParserOptions) {
        private var title: String? = null
        private var section = Section.NONE
        private var day: DayBuilder? = null
        private val days = mutableListOf<DayBuilder>()
        private val tripNotes = mutableListOf<String>()
        private val flights = mutableListOf<ParsedFlight>()
        private val hotels = mutableListOf<ParsedHotel>()
        private val issues = mutableListOf<ParseIssue>()
        private lateinit var years: YearResolver

        fun parse(text: String): ParsedTrip {
            val lines = text.removePrefix("﻿").lines().mapIndexedNotNull { i, raw -> normalize(i + 1, raw) }
            val referenceYear = lines.asSequence()
                .flatMap { DateTimeRules.findDates(it.text, options.dayFirst) }
                .firstNotNullOfOrNull { it.value.year } ?: options.defaultYear
            years = YearResolver(referenceYear)

            lines.forEach(::process)
            closeDay()
            inferMissingDayDates()

            return ParsedTrip(
                title = title ?: options.fallbackTitle,
                notes = tripNotes.toList(),
                flights = flights.toList(),
                hotels = hotels.toList(),
                days = days.map { ParsedDay(it.number, it.date, it.city, it.title, it.items.toList(), it.source) },
                issues = issues.sortedBy { it.line.number },
            )
        }

        // ---- line normalisation -------------------------------------------------------------

        private fun normalize(number: Int, raw: String): Line? {
            var t = raw.trim()
            if (t.isEmpty() || t.startsWith(">") || t.startsWith("//") || t.startsWith("<!--")) return null
            if (horizontalRule.matches(t)) return null
            var heading = 0
            headingRegex.matchEntire(t)?.let {
                heading = it.groupValues[1].length
                t = it.groupValues[2].trimEnd('#', ' ')
            }
            var bullet = false
            bulletRegex.matchEntire(t)?.let {
                bullet = true
                t = it.groupValues[1]
            }
            t = t.replace(checkbox, "")
                .replace(markdownLink, "$1")
                .replace("**", "").replace("__", "").replace("~~", "").replace("`", "")
                // Word and pandoc turn ' and " into curly quotes; keep names comparable.
                .replace('\u2018', '\'').replace('\u2019', '\'').replace('\u201C', '"').replace('\u201D', '"')
                .replace(Regex("\\s+"), " ")
                .trim()
            if (t.isEmpty()) return null
            return Line(SourceLine(number, raw.trimEnd()), heading, bullet, t)
        }

        // ---- dispatch --------------------------------------------------------------------------

        private fun process(line: Line) {
            val t = line.text

            sectionHeader.matchEntire(t)?.let {
                if (line.heading > 0 || !line.bullet) {
                    closeDay()
                    section = sectionFor(it.groupValues[1])
                    return
                }
            }
            dayHeader(line)?.let {
                closeDay()
                day = it
                section = Section.DAY
                return
            }
            if (title == null) {
                tripTitle.matchEntire(t)?.let { title = it.groupValues[1].trim(); return }
            }
            if (title == null && section == Section.NONE && days.isEmpty() &&
                (line.heading == 1 || (line.heading == 0 && !line.bullet && !keyValue.matches(t))) &&
                notePrefix.find(t) == null && flightPrefix.find(t) == null && hotelPrefix.find(t) == null
            ) {
                title = t
                return
            }
            if (line.heading > 0) return // an unrecognised sub-heading such as "### Morning": structure only

            notePrefix.matchEntire(t)?.let { addNote(it.groupValues[1], null, line.source, 1f, null); return }
            flightPrefix.matchEntire(t)?.let { addFlight(it.groupValues[1], line.source, explicit = true); return }
            hotelPrefix.matchEntire(t)?.let { addHotel(it.groupValues[1], line.source, explicit = true); return }
            stayAt.matchEntire(t)?.let { addHotel(it.groupValues[1], line.source, explicit = true); return }

            when (section) {
                Section.FLIGHTS -> addFlight(t, line.source, explicit = true)
                Section.HOTELS -> addHotel(t, line.source, explicit = true)
                Section.NOTES -> tripNotes += t
                Section.DAY -> dayLine(line)
                Section.NONE -> if (looksLikeFlight(t)) addFlight(t, line.source, explicit = false) else tripNotes += t
            }
        }

        private fun sectionFor(word: String): Section {
            val w = word.lowercase()
            return when {
                w.startsWith("flight") || w.startsWith("air") -> Section.FLIGHTS
                w.startsWith("note") || w.startsWith("tip") -> Section.NOTES
                else -> Section.HOTELS
            }
        }

        private fun closeDay() {
            day?.let { days += it }
            day = null
        }

        // ---- days ------------------------------------------------------------------------------

        private fun dayHeader(line: Line): DayBuilder? {
            val t = line.text
            var number: Int? = null
            val rest: String
            val dayMatch = dayNumber.matchEntire(t)
            if (dayMatch != null) {
                number = dayMatch.groupValues[1].toInt()
                rest = dayMatch.groupValues[2]
            } else {
                if (line.bullet && !t.endsWith(":")) return null
                // In a Flights/Hotels list, "Dec 5–9 Memmo Alfama" is an entry, not a new day.
                if (line.heading == 0 && (section == Section.FLIGHTS || section == Section.HOTELS)) return null
                val withoutWeekday = t.replace(leadingWeekday, "")
                val dates = DateTimeRules.findDates(withoutWeekday, options.dayFirst)
                val first = dates.firstOrNull() ?: return null
                if (first.range.first > 1) return null
                val masked = DateTimeRules.mask(withoutWeekday, dates.map { it.range })
                if (DateTimeRules.findTimes(masked).isNotEmpty()) return null
                if (masked.trim().split(' ').count { it.isNotBlank() } > 8) return null
                rest = withoutWeekday
            }

            val dates = DateTimeRules.findDates(rest, options.dayFirst)
            val firstDate = dates.firstOrNull()
            val date = firstDate?.let { years.resolve(it.value) }
            if (firstDate?.value?.ambiguous == true) {
                issues += ParseIssue(
                    line.source,
                    "The date \"${rest.substring(firstDate.range)}\" could be read two ways; using $date.",
                    "Write dates as YYYY-MM-DD, e.g. 2026-12-05.",
                )
            }
            val titleText = DateTimeRules.mask(rest, listOfNotNull(firstDate?.range))
                .replace(DateTimeRules.weekdayWord, " ")
                .replace(Regex("[()\\[\\]]"), " ")
            val parts = titleText.split(titleSeparators).map { it.trim(' ', ',', '.', '-', '–', '—') }.filter { it.isNotBlank() }
            val dayTitle = parts.joinToString(" – ")
            val city = parts.lastOrNull()?.takeUnless { multiCity.containsMatchIn(it) }

            return DayBuilder(
                number = number ?: (days.size + 1),
                explicitNumber = number != null,
                date = date,
                city = city,
                title = dayTitle,
                source = line.source,
            )
        }

        private fun dayLine(line: Line) {
            val current = day ?: return
            val t = line.text
            if (looksLikeFlight(t)) {
                addFlight(t, line.source, explicit = false)
                return
            }
            val lead = DateTimeRules.leadingTime(t)
            val body = (lead?.rest ?: t).trim()
            if (body.isEmpty()) {
                addNote(t, null, line.source, 0.7f, "A time with nothing after it. Add what happens at that time.")
                return
            }
            val start = lead?.start
            val end = lead?.end

            val at = body.indexOf('@')
            if (at >= 0) {
                val label = body.substring(0, at).trim().trimEnd('-', '–', '—', ':', ',').trim()
                val query = body.substring(at + 1).trim()
                if (query.isNotEmpty()) {
                    addPlace(label.ifEmpty { query }, query, start, end, line.source, 1f, null, current)
                    return
                }
            }
            activityAt.matchEntire(body)?.let {
                addPlace(
                    it.groupValues[1], it.groupValues[2], start, end, line.source, 0.9f,
                    "Write \"${it.groupValues[1]} @ ${it.groupValues[2]}\" so it's clear which part is the place.",
                    current,
                )
                return
            }
            if (nonPlace.containsMatchIn(body)) {
                addNote(body, start, line.source, 0.9f, "Kept as a note. If it should be on the map, write \"Activity @ Place\".")
                return
            }
            val words = body.split(' ').count { it.isNotBlank() }
            when {
                lead != null || line.bullet -> addPlace(body, body, start, end, line.source, 1f, null, current)
                words <= 8 && !body.endsWith('.') -> addPlace(
                    body, body, null, null, line.source, 0.7f,
                    "Start the line with \"- \" or a time (09:00) so it's clearly a stop.", current,
                )
                else -> addNote(
                    body, null, line.source, 0.7f,
                    "Kept as a note. Start it with \"Note:\" to confirm, or with \"- \" to make it a stop.",
                )
            }
        }

        private fun inferMissingDayDates() {
            for ((i, d) in days.withIndex()) {
                if (d.date != null) continue
                val prevIndex = (i - 1 downTo 0).firstOrNull { days[it].date != null }
                val nextIndex = (i + 1 until days.size).firstOrNull { days[it].date != null }
                val ref = prevIndex ?: nextIndex
                if (ref == null) {
                    issues += ParseIssue(
                        d.source, "No date found for this day.",
                        "Add the date to the day header: \"## Day ${d.number} – 2026-12-05 – City\".",
                    )
                    continue
                }
                val r = days[ref]
                val offset = if (d.explicitNumber && r.explicitNumber) d.number - r.number else i - ref
                d.date = r.date!!.plusDays(offset.toLong())
                issues += ParseIssue(
                    d.source, "No date found for this day; assumed ${d.date}.",
                    "Add the date to the day header: \"## Day ${d.number} – ${d.date} – City\".",
                )
            }
        }

        // ---- items -----------------------------------------------------------------------------

        private fun addNote(text: String, time: LocalTime?, source: SourceLine, confidence: Float, hint: String?) {
            val current = day
            if (current == null) {
                tripNotes += text
                return
            }
            current.items += ParsedNote(text.trim(), time, source, confidence)
            if (hint != null) issues += ParseIssue(source, "Not sure what \"${text.trim()}\" is.", hint)
        }

        private fun addPlace(
            label: String, query: String, start: LocalTime?, end: LocalTime?,
            source: SourceLine, confidence: Float, hint: String?, current: DayBuilder,
        ) {
            var q = query.trim()
            var l = label.trim()
            var cityHint: String? = null
            cityInParens.find(q)?.let {
                cityHint = it.groupValues[1].trim()
                q = q.removeRange(it.range).trim()
            }
            cityInParens.find(l)?.let { l = l.removeRange(it.range).trim() }
            current.items += ParsedPlace(
                label = l.ifEmpty { q },
                query = q,
                cityHint = cityHint ?: current.city,
                start = start,
                end = end,
                source = source,
                confidence = confidence,
            )
            if (hint != null) issues += ParseIssue(source, "Guessed that \"$q\" is a place to visit.", hint)
        }

        private fun looksLikeFlight(t: String): Boolean {
            val masked = DateTimeRules.mask(t, DateTimeRules.findDates(t, options.dayFirst).map { it.range })
            return airportPair.containsMatchIn(masked) && flightNumber.containsMatchIn(masked)
        }

        private fun addFlight(text: String, source: SourceLine, explicit: Boolean) {
            val dates = DateTimeRules.findDates(text, options.dayFirst)
            val resolved = dates.map { years.resolve(it.value) }
            var masked = DateTimeRules.mask(text, dates.map { it.range })

            var from: String? = null
            var to: String? = null
            val pair = airportPair.find(masked)
            if (pair != null) {
                from = pair.groupValues[1]
                to = pair.groupValues[2]
                masked = DateTimeRules.mask(masked, listOf(pair.range))
            } else {
                val codes = parenCode.findAll(masked).map { it.groupValues[1] }.toList()
                from = codes.getOrNull(0)
                to = codes.getOrNull(1)
            }
            val number = flightNumber.find(masked)
            if (number != null) masked = DateTimeRules.mask(masked, listOf(number.range))
            val flightNo = number?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }

            val times = DateTimeRules.findTimes(masked)
            val departTime = times.getOrNull(0)?.value?.toLocalTime()
            val arriveTime = times.getOrNull(1)?.value?.toLocalTime()
            val departDate = resolved.firstOrNull() ?: day?.date
            val firstTimeEnd = times.firstOrNull()?.range?.last
            val arriveIndex = if (firstTimeEnd != null) {
                dates.indexOfFirst { it.range.first > firstTimeEnd }
            } else if (dates.size > 1) 1 else -1
            val arriveDate = resolved.getOrNull(arriveIndex) ?: departDate?.let {
                when {
                    plusOneDay.containsMatchIn(text) -> it.plusDays(1)
                    departTime != null && arriveTime != null && arriveTime.isBefore(departTime) -> it.plusDays(1)
                    else -> it
                }
            }

            val missing = buildList {
                if (flightNo == null) add("flight number (TP 204)")
                if (from == null || to == null) add("airports (JFK → LIS)")
                if (departDate == null) add("date (2026-12-04)")
                if (departTime == null) add("departure time (18:30)")
            }
            val confidence = when {
                missing.isEmpty() && explicit -> 1f
                missing.isEmpty() -> 0.9f
                else -> 0.7f
            }
            flights += ParsedFlight(flightNo, from, to, departDate, departTime, arriveDate, arriveTime, source, confidence)
            when {
                missing.isNotEmpty() -> issues += ParseIssue(
                    source, "Flight is missing: ${missing.joinToString(", ")}.",
                    "Template: Flight: TP 204 · JFK → LIS · 2026-12-04 18:30 → 2026-12-05 06:40",
                )
                !explicit -> issues += ParseIssue(
                    source, "Guessed this is a flight.", "Start the line with \"Flight:\" to confirm.",
                )
            }
        }

        private fun addHotel(text: String, source: SourceLine, explicit: Boolean) {
            var checkIn: LocalDate? = null
            var checkOut: LocalDate? = null
            var checkInTime: LocalTime? = null
            var checkOutTime: LocalTime? = null
            val masks = mutableListOf<IntRange>()

            val range = DateTimeRules.findDayRange(text)
            val dates = if (range != null) {
                masks += range.range
                checkIn = years.resolve(range.value.first)
                checkOut = years.resolve(range.value.second)
                emptyList()
            } else {
                DateTimeRules.findDates(text, options.dayFirst)
            }

            var inSpan: IntRange? = null
            var outSpan: IntRange? = null
            for (d in dates) {
                masks += d.range
                val resolved = years.resolve(d.value)
                val before = text.substring(maxOf(0, d.range.first - 16), d.range.first).lowercase()
                val isOut = outWords.containsMatchIn(before)
                val isIn = inWords.containsMatchIn(before)
                when {
                    isOut && checkOut == null -> { checkOut = resolved; outSpan = d.range }
                    isIn && checkIn == null -> { checkIn = resolved; inSpan = d.range }
                    checkIn == null -> { checkIn = resolved; inSpan = d.range }
                    checkOut == null -> { checkOut = resolved; outSpan = d.range }
                }
            }

            var masked = DateTimeRules.mask(text, masks)
            nights.find(masked)?.let {
                if (checkOut == null) checkOut = (checkIn ?: day?.date)?.plusDays(it.groupValues[1].toLong())
                masked = DateTimeRules.mask(masked, listOf(it.range))
            }
            val times = DateTimeRules.findTimes(masked)
            for (t in times) {
                val nearestDate = listOfNotNull(inSpan, outSpan).filter { it.last < t.range.first }.maxByOrNull { it.last }
                when {
                    nearestDate != null && nearestDate == outSpan -> checkOutTime = t.value.toLocalTime()
                    nearestDate != null && nearestDate == inSpan -> checkInTime = t.value.toLocalTime()
                }
            }
            masked = DateTimeRules.mask(masked, times.map { it.range })
            if (checkIn == null) checkIn = day?.date

            // Connector words left between masked dates: "Mar 29 to Apr 2" -> "        to      ".
            val cleaned = masked.replace(hotelKeywords, " ").replace(danglingConnector, " ")
            val parts = cleaned.split(hotelSeparators)
                .map { it.trim().trim(',', ':', ';', '.', '-', '–', '—').trim() }
                .filter { it.isNotBlank() }
            var name: String
            var address: String?
            if (parts.size >= 2) {
                name = parts[0]
                address = parts.drop(1).joinToString(", ")
            } else {
                val single = parts.firstOrNull().orEmpty()
                val comma = single.indexOf(',')
                if (comma > 0) {
                    name = single.substring(0, comma).trim()
                    address = single.substring(comma + 1).trim().ifEmpty { null }
                } else {
                    name = single
                    address = null
                }
            }
            name = name.replace(Regex("\\s+"), " ")
            address = address?.replace(Regex("\\s+"), " ")?.replace(Regex(",\\s*,"), ",")

            val missing = buildList {
                if (name.isBlank()) add("hotel name")
                if (checkIn == null) add("check-in date")
                if (checkOut == null) add("check-out date")
            }
            if (name.isBlank()) name = "Hotel"
            val confidence = if (missing.isEmpty() && explicit) 1f else 0.8f
            hotels += ParsedHotel(name, address, checkIn, checkOut, checkInTime, checkOutTime, source, confidence)
            if (missing.isNotEmpty()) {
                issues += ParseIssue(
                    source, "Hotel is missing: ${missing.joinToString(", ")}.",
                    "Template: Hotel: Name · Address, City · check-in 2026-12-05 · check-out 2026-12-09",
                )
            }
        }
    }

    private companion object {
        val horizontalRule = Regex("""^([-*_]\s*){3,}$""")
        val headingRegex = Regex("""^(#{1,6})\s+(.*)$""")
        val bulletRegex = Regex("""^(?:[-*+•▪◦‣]|\d{1,2}[.)])\s+(.*)$""")
        val checkbox = Regex("""^\[[ xX]]\s*""")
        val markdownLink = Regex("""\[([^\]]+)]\([^)]*\)""")
        val keyValue = Regex("""^[\p{L} ]{2,24}:\s*\S.*$""")

        val sectionHeader = Regex(
            """^(flights?|air ?travel|hotels?|stays?|accommodations?|lodging|notes?|tips?)\s*:?$""",
            RegexOption.IGNORE_CASE,
        )
        val dayNumber = Regex("""^day\s*(\d{1,3})\b\s*[:.\-–—]?\s*(.*)$""", RegexOption.IGNORE_CASE)
        val leadingWeekday = Regex(
            """^(?:mon|tue|wed|thu|fri|sat|sun)[a-z]*\.?,?\s+""",
            RegexOption.IGNORE_CASE,
        )
        val titleSeparators = Regex("""\s*[–—|·:,]\s*|\s+-\s+""")
        val multiCity = Regex("""→|->|\bto\b|&|/|\band\b""", RegexOption.IGNORE_CASE)

        val tripTitle = Regex("""^(?:trip(?: name)?|title)\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)
        val notePrefix = Regex("""^(?:note|notes|tip|tips|reminder|todo|to-do)\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
        val flightPrefix = Regex("""^(?:flight|✈️?)\s*[:\-–—#]?\s*(.+)$""", RegexOption.IGNORE_CASE)
        val hotelPrefix = Regex(
            """^(?:hotel|stay|airbnb|accommodation|lodging|check[- ]?in)\s*[:\-–—]\s*(.+)$""",
            RegexOption.IGNORE_CASE,
        )
        val stayAt = Regex("""^(?:stay(?:ing)?|check[- ]?in)\s+at\s+(.+)$""", RegexOption.IGNORE_CASE)

        val airportPair = Regex("""\b([A-Z]{3})\s*(?:→|->|–|—|-|>|\bto\b)\s*([A-Z]{3})\b""")
        val parenCode = Regex("""\(([A-Z]{3})\)""")
        val flightNumber = Regex("""\b([A-Z]{2}|[A-Z]\d|\d[A-Z])\s?(\d{1,4})\b""")
        val plusOneDay = Regex("""\(\s*\+1\s*\)|\+1\s*day""", RegexOption.IGNORE_CASE)

        val activityAt = Regex(
            """^(breakfast|brunch|lunch|dinner|drinks|coffee|tea|snacks?|dessert|(?:[\p{L}]+ )?tasting|tour|show|concert|""" +
                """meeting|meet up|walk|hike|swim|shopping|picnic|sunset|sunrise)\s+(?:at|in)\s+(.+)$""",
            RegexOption.IGNORE_CASE,
        )
        val nonPlace = Regex(
            """^(?:check[- ]?(?:in|out)|drive|driving|depart|departure|leave|head (?:back|home|to)|travel|transfer|""" +
                """pick[- ]?up|drop[- ]?off|return|free time|rest|relax|breakfast|brunch|lunch|dinner|nap|sleep|""" +
                """pack|wake up|get ready)\b""",
            RegexOption.IGNORE_CASE,
        )
        val cityInParens = Regex("""\(([^()]{2,40})\)\s*$""")

        val outWords = Regex("""check[- ]?out|\bout\b|until|till|depart|→|\bto\b""")
        val inWords = Regex("""check[- ]?in|\bin\b|from|arrive""")
        val nights = Regex("""\b(\d{1,2})\s*nights?\b""", RegexOption.IGNORE_CASE)
        val hotelKeywords = Regex(
            """\b(?:check[- ]?in|check[- ]?out|checkin|checkout|from|until|till|arrive|depart)\b\s*:?""",
            RegexOption.IGNORE_CASE,
        )
        val danglingConnector = Regex("""(?:\s{2,}|^)(?:to|until|till|and|-|–|—|→)(?=\s{2,}|\s*$)""")
        val hotelSeparators = Regex("""\s*(?:·|\||;|@|\s[–—-]\s|→)\s*""")
    }
}
