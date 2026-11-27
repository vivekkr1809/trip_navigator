package com.tripnavigator.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class DateTimeRulesTest {

    private fun firstDate(text: String, dayFirst: Boolean = true) = DateTimeRules.findDates(text, dayFirst).first().value

    @Test fun isoDates() = assertEquals(PartialDate(2026, 12, 5), firstDate("Day 1 – 2026-12-05 – Lisbon"))

    @Test fun writtenDates() {
        assertEquals(PartialDate(2026, 12, 12), firstDate("Friday, December 12th, 2026"))
        assertEquals(PartialDate(null, 12, 12), firstDate("Dec 12: Porto"))
        assertEquals(PartialDate(2026, 12, 12), firstDate("12 Dec 2026"))
        assertEquals(PartialDate(null, 3, 1), firstDate("1st of March"))
    }

    @Test fun numericDatesPreferTheUnambiguousReading() {
        assertEquals(PartialDate(2026, 12, 25), firstDate("25/12/2026"))
        assertEquals(PartialDate(2026, 12, 25), firstDate("12/25/2026"))
        val ambiguous = firstDate("05/06/2026")
        assertEquals(6, ambiguous.month)
        assertTrue(ambiguous.ambiguous)
        assertEquals(5, firstDate("05/06/2026", dayFirst = false).month)
    }

    @Test fun timesAreNotMistakenForDates() {
        assertTrue(DateTimeRules.findDates("10.30 Pena Palace").isEmpty())
        assertTrue(DateTimeRules.findDates("Dec 9:30").isEmpty())
    }

    @Test fun leadingTimes() {
        assertEquals(LeadingTime(LocalTime.of(9, 0), null, "Belém Tower"), DateTimeRules.leadingTime("09:00 Belém Tower"))
        assertEquals(
            LeadingTime(LocalTime.of(10, 30), LocalTime.of(12, 0), "Jerónimos"),
            DateTimeRules.leadingTime("10:30–12:00 Jerónimos"),
        )
        assertEquals(LocalTime.of(21, 15), DateTimeRules.leadingTime("9:15pm - Fado show")!!.start)
        assertEquals(LocalTime.of(14, 0), DateTimeRules.leadingTime("14h Lunch")!!.start)
        assertEquals(LocalTime.of(14, 30), DateTimeRules.leadingTime("14h30 Lunch")!!.start)
        // "1–3pm": the start takes the end's pm.
        assertEquals(LocalTime.of(13, 0), DateTimeRules.leadingTime("1-3pm Beach")!!.start)
        assertEquals(LocalTime.of(9, 30), DateTimeRules.leadingTime("9.30 Pena")!!.start)
    }

    @Test fun addressesAreNotTimes() {
        assertNull(DateTimeRules.leadingTime("27 Rua Augusta"))
        assertNull(DateTimeRules.leadingTime("Tower Bridge"))
        assertNull(DateTimeRules.leadingTime("25:00 nowhere"))
    }

    @Test fun dayRanges() {
        val r = DateTimeRules.findDayRange("Memmo Alfama, Dec 5–9")!!.value
        assertEquals(PartialDate(null, 12, 5) to PartialDate(null, 12, 9), r)
        assertEquals(PartialDate(2026, 12, 5), DateTimeRules.findDayRange("5-9 December 2026")!!.value.first)
    }

    @Test fun yearRollsOverAtNewYear() {
        val y = YearResolver(2026)
        assertEquals(LocalDate.of(2026, 12, 30), y.resolve(PartialDate(null, 12, 30)))
        assertEquals(LocalDate.of(2027, 1, 2), y.resolve(PartialDate(null, 1, 2)))
    }
}
