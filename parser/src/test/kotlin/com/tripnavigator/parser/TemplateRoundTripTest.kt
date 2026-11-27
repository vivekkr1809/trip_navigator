package com.tripnavigator.parser

import com.tripnavigator.parser.extract.DocxExtractor
import com.tripnavigator.parser.extract.PlanExtractor
import com.tripnavigator.parser.extract.PlanFormat
import com.tripnavigator.parser.template.TemplateFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * The shipped templates are a promise: whatever format the user picks, the parser reads it
 * completely (no guesses, no issues) and gets the same trip.
 */
class TemplateRoundTripTest {

    private val dir = templatesDir()
    private val md = File(dir, "trip-template.md").readText()

    @Test fun markdownTemplateParsesWithFullConfidence() {
        val trip = parser().parse(md)
        assertEquals(emptyList<Any>(), trip.issues)
        assertTrue(trip.allItems.all { it.confidence == 1f })

        assertEquals("Portugal Winter Trip", trip.title)
        assertEquals(listOf("Travelers: 2", "Car: rental from Lisbon airport"), trip.notes)
        assertEquals(3, trip.flights.size)
        assertEquals(2, trip.hotels.size)
        assertEquals(7, trip.days.size)
        assertEquals(LocalDate.of(2026, 12, 5), trip.days.first().date)
        assertEquals(LocalDate.of(2026, 12, 11), trip.days.last().date)
        assertEquals("Lisbon", trip.days.first().city)
    }

    @Test fun allFormatsGiveTheSameTrip() {
        val fromMd = parser().parse(md).withoutSources()
        val txt = PlanExtractor.extract(File(dir, "trip-template.txt").inputStream(), PlanFormat.TXT)
        val docx = PlanExtractor.extract(File(dir, "trip-template.docx").inputStream(), PlanFormat.DOCX)

        val fromTxt = parser().parse(txt)
        val fromDocx = parser().parse(docx)
        assertEquals(emptyList<Any>(), fromTxt.issues)
        assertEquals(emptyList<Any>(), fromDocx.issues)
        assertEquals(fromMd, fromTxt.withoutSources())
        assertEquals(fromMd, fromDocx.withoutSources())
    }

    /** Word files written by other tools (pandoc, LibreOffice) use different styles for lists and quotes. */
    @Test fun thirdPartyDocxFilesParseTheSame() {
        val expected = parser().parse(md).withoutSources()
        for (name in listOf("pandoc-template.docx", "libreoffice-template.docx")) {
            val text = javaClass.getResourceAsStream("/$name")!!.use { PlanExtractor.extract(it, PlanFormat.DOCX) }
            val trip = parser().parse(text)
            assertEquals(name, emptyList<Any>(), trip.issues)
            val actual = trip.withoutSources()
            assertEquals(name, expected.title, actual.title)
            assertEquals(name, expected.flights, actual.flights)
            assertEquals(name, expected.hotels, actual.hotels)
            assertEquals(name, expected.days, actual.days)
        }
    }

    @Test fun committedTemplatesAreUpToDate() {
        for (name in listOf("trip-template", "trip-template-blank")) {
            val source = File(dir, "$name.md").readText()
            assertEquals(
                "$name.txt is stale; run ./gradlew :parser:generateTemplates",
                TemplateFormats.markdownToText(source), File(dir, "$name.txt").readText(),
            )
            val docxText = DocxExtractor.extract(File(dir, "$name.docx").inputStream())
            assertEquals("$name.docx is stale; run ./gradlew :parser:generateTemplates", source.trimEnd(), docxText)
        }
    }

    @Test fun blankTemplateParsesWithFullConfidence() {
        val trip = parser().parse(File(dir, "trip-template-blank.md").readText())
        assertEquals(emptyList<Any>(), trip.issues)
        assertEquals(3, trip.days.size)
    }
}
