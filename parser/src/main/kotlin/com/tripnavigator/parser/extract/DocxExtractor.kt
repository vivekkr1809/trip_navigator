package com.tripnavigator.parser.extract

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Minimal .docx reader: streams `word/document.xml` out of the zip and emits one line per
 * paragraph, as Markdown (headings become `#`, list paragraphs become `- `).
 * Uses SAX, which exists on both the JVM and Android, instead of Apache POI.
 */
object DocxExtractor {
    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"

    fun extract(input: InputStream): String {
        val xml = documentXml(input) ?: throw IllegalArgumentException("Not a Word document (word/document.xml missing).")
        val handler = Handler()
        val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true }
        // Disable DTDs and external entities where the platform parser supports it (XXE hardening).
        listOf(
            "http://apache.org/xml/features/disallow-doctype-decl" to true,
            "http://xml.org/sax/features/external-general-entities" to false,
            "http://xml.org/sax/features/external-parameter-entities" to false,
        ).forEach { (feature, value) -> runCatching { factory.setFeature(feature, value) } }
        factory.newSAXParser().parse(InputSource(ByteArrayInputStream(xml)), handler)
        return handler.lines.joinToString("\n").trimEnd()
    }

    private fun documentXml(input: InputStream): ByteArray? {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: return null
                if (entry.name == "word/document.xml") return PlanExtractor.readLimited(zip)
            }
        }
    }

    private class Handler : DefaultHandler() {
        val lines = mutableListOf<String>()
        private val text = StringBuilder()
        private var inParagraph = false
        private var inText = false
        private var style: String? = null
        private var isList = false

        override fun startElement(uri: String, localName: String, qName: String, attributes: Attributes) {
            if (uri != W) return
            when (localName) {
                "p" -> { inParagraph = true; text.setLength(0); style = null; isList = false }
                "pStyle" -> style = attributes.getValue(W, "val")
                "numPr" -> isList = true
                "t" -> inText = true
                "tab" -> if (inParagraph) text.append(' ')
                "br", "cr" -> if (inParagraph) text.append('\n')
            }
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            if (uri != W) return
            when (localName) {
                "t" -> inText = false
                "p" -> {
                    inParagraph = false
                    emit()
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inText) text.append(ch, start, length)
        }

        private fun emit() {
            val parts = text.toString().split('\n')
            val s = style?.lowercase().orEmpty()
            val headingLevel = when {
                s == "title" -> 1
                else -> Regex("""heading\s*(\d)""").find(s)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""(?:berschrift|titre|titolo|ttulo)\s*(\d)""").find(s)?.groupValues?.get(1)?.toIntOrNull()
            }
            val prefix = when {
                headingLevel != null -> "#".repeat(headingLevel.coerceIn(1, 6)) + " "
                isList || s.contains("list") -> "- "
                s.contains("quote") || s == "blocktext" -> "> "
                else -> ""
            }
            parts.forEachIndexed { i, part ->
                var line = part.trim()
                if (line.startsWith("•")) line = line.removePrefix("•").trim()
                if (line.isEmpty()) {
                    lines += ""
                } else {
                    val p = if (i == 0) prefix else ""
                    lines += if (p == "> " && line.startsWith(">")) line else p + line
                }
            }
        }
    }
}
