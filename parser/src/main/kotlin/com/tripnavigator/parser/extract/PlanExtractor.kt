package com.tripnavigator.parser.extract

import java.io.InputStream
import java.nio.charset.Charset

enum class PlanFormat(val extension: String, val mimeType: String) {
    MD("md", "text/markdown"),
    TXT("txt", "text/plain"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
}

/** Turns a plan file into Markdown-flavoured text that [com.tripnavigator.parser.TripParser] reads. */
object PlanExtractor {

    /** Largest file we accept; trip plans are tiny, this guards against zip bombs. */
    const val MAX_BYTES = 20L * 1024 * 1024

    fun formatFor(fileName: String?, mimeType: String?): PlanFormat? {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase()
        return when {
            ext == "docx" || mimeType == PlanFormat.DOCX.mimeType -> PlanFormat.DOCX
            ext == "md" || ext == "markdown" || mimeType == "text/markdown" || mimeType == "text/x-markdown" -> PlanFormat.MD
            ext == "txt" || ext == "text" || mimeType?.startsWith("text/") == true -> PlanFormat.TXT
            else -> null
        }
    }

    fun extract(input: InputStream, format: PlanFormat): String = when (format) {
        PlanFormat.DOCX -> DocxExtractor.extract(input)
        PlanFormat.MD, PlanFormat.TXT -> decodeText(readLimited(input))
    }

    /** Reads at most [MAX_BYTES]; avoids InputStream.readNBytes, which needs Android 13. */
    internal fun readLimited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            require(total <= MAX_BYTES) { "File is too large (over ${MAX_BYTES / 1024 / 1024} MB)." }
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** UTF-8 by default; honours UTF-16 byte-order marks that Windows editors like to write. */
    fun decodeText(bytes: ByteArray): String {
        val charset: Charset = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> Charsets.UTF_16LE
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(bytes, charset).removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
    }
}
