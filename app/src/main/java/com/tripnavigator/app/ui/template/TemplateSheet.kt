package com.tripnavigator.app.ui.template

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tripnavigator.parser.extract.PlanFormat

/**
 * "Get a template": pick the example or blank template and a format, then save it to the
 * phone, share it (e.g. email it to yourself), or start editing it right in the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateSheet(onDismiss: () -> Unit, onEditInApp: (String) -> Unit) {
    val context = LocalContext.current
    val exporter = remember { TemplateExporter(context) }
    var kind by rememberSaveable { mutableStateOf(TemplateKind.EXAMPLE) }
    var format by rememberSaveable { mutableStateOf(PlanFormat.DOCX) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mimeType)) { uri ->
        if (uri != null) {
            runCatching { exporter.writeTo(uri, kind, format) }
                .onSuccess { Toast.makeText(context, "Template saved", Toast.LENGTH_SHORT).show(); onDismiss() }
                .onFailure { Toast.makeText(context, "Couldn't save: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("Get a trip plan template", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "Write your plan in this layout and the app reads every line. Free-form plans work too, " +
                    "but the template avoids guesswork.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(16.dp))
            TemplateKind.entries.forEach { k ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = kind == k, onClick = { kind = k }).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = kind == k, onClick = { kind = k })
                    Column {
                        Text(k.title, style = MaterialTheme.typography.titleSmall)
                        Text(k.description, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Format", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(PlanFormat.DOCX to "Word (.docx)", PlanFormat.MD to "Markdown (.md)", PlanFormat.TXT to "Text (.txt)")
                    .forEach { (f, label) -> FilterChip(selected = format == f, onClick = { format = f }, label = { Text(label) }) }
            }
            Spacer(Modifier.height(16.dp))
            Button(onClick = { save.launch(exporter.fileName(kind, format)) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Save, null)
                Text("  Save to phone")
            }
            OutlinedButton(
                onClick = { context.startActivity(exporter.shareIntent(kind, format)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Share, null)
                Text("  Share or email")
            }
            TextButton(onClick = { onEditInApp(exporter.text(kind)) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Edit, null)
                Text("  Write the plan in the app instead")
            }
        }
    }
}
