package com.tripnavigator.parser.template

import com.tripnavigator.parser.extract.DocxWriter
import java.io.File

/** Converts the Markdown trip template into the other formats the app offers. */
object TemplateFormats {

    /** Plain text: drop the "#" heading marks, keep "- " bullets, turn "> " comments into "// ". */
    fun markdownToText(markdown: String): String = markdown.replace("\r\n", "\n").lines().joinToString("\n") { line ->
        when {
            line.startsWith(">") -> "//" + line.removePrefix(">")
            line.startsWith("#") -> line.trimStart('#').trim()
            else -> line
        }
    }.trimEnd() + "\n"

    fun markdownToDocx(markdown: String): ByteArray = DocxWriter.write(markdown)
}

/** Gradle `:parser:generateTemplates` entry point: writes .txt and .docx next to every .md template. */
fun main(args: Array<String>) {
    val dir = File(args.firstOrNull() ?: error("Pass the templates directory"))
    val sources = dir.listFiles { f -> f.extension == "md" }.orEmpty().sortedBy { it.name }
    require(sources.isNotEmpty()) { "No .md templates in $dir" }
    for (md in sources) {
        val text = md.readText()
        File(dir, md.nameWithoutExtension + ".txt").writeText(TemplateFormats.markdownToText(text))
        File(dir, md.nameWithoutExtension + ".docx").writeBytes(TemplateFormats.markdownToDocx(text))
        println("Generated ${md.nameWithoutExtension}.txt and .docx")
    }
}
