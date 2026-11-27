package com.tripnavigator.app.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tripnavigator.parser.extract.PlanExtractor
import com.tripnavigator.parser.extract.PlanFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads a txt/md/docx document the user picked or shared into plan text. */
class PlanLoader(private val context: Context) {

    suspend fun load(uri: Uri): PendingPlan = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment
        val format = PlanExtractor.formatFor(name, resolver.getType(uri))
            ?: throw IllegalArgumentException("Unsupported file \"${name ?: uri}\". Use a .txt, .md or .docx file.")
        val text = resolver.openInputStream(uri)?.use { PlanExtractor.extract(it, format) }
            ?: throw IllegalArgumentException("Couldn't open \"$name\".")
        PendingPlan(text = text, sourceName = name)
    }

    /** Text shared from another app (e.g. a note) rather than a file. */
    fun fromSharedText(text: String, subject: String?): PendingPlan = PendingPlan(text = text, sourceName = subject)

    companion object {
        /** MIME types offered in the file picker. Many file managers report .md as octet-stream. */
        val PICKER_MIME_TYPES = arrayOf(
            "text/plain", "text/markdown", "text/x-markdown", PlanFormat.DOCX.mimeType, "application/octet-stream",
        )
    }
}
