package com.tripnavigator.app.ui.template

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.tripnavigator.parser.extract.PlanFormat
import java.io.File

enum class TemplateKind(val baseName: String, val title: String, val description: String) {
    EXAMPLE("trip-template", "Example trip", "A filled-in 7-day Portugal trip to copy from"),
    BLANK("trip-template-blank", "Blank template", "The same layout with placeholders to replace"),
}

/** Gives the user the bundled trip templates (docs/templates) as md, txt or docx. */
class TemplateExporter(private val context: Context) {

    fun bytes(kind: TemplateKind, format: PlanFormat): ByteArray =
        context.assets.open(fileName(kind, format)).use { it.readBytes() }

    fun text(kind: TemplateKind): String = String(bytes(kind, PlanFormat.MD), Charsets.UTF_8)

    fun fileName(kind: TemplateKind, format: PlanFormat) = "${kind.baseName}.${format.extension}"

    fun writeTo(uri: Uri, kind: TemplateKind, format: PlanFormat) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes(kind, format)) }
            ?: error("Couldn't write the file")
    }

    fun shareIntent(kind: TemplateKind, format: PlanFormat): Intent {
        val dir = File(context.cacheDir, "templates").apply { mkdirs() }
        val file = File(dir, fileName(kind, format)).apply { writeBytes(bytes(kind, format)) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Trip plan template")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share template")
    }
}
