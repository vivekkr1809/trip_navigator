package com.tripnavigator.app.ui.template

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** The template rules, shown from the import review screen. */
val FORMAT_RULES = listOf(
    "# Trip name" to "The first heading (or first line) is the trip name.",
    "## Flights / ## Hotels" to "Sections for flights and hotels. A \"Flight:\" or \"Hotel:\" line also works inside a day.",
    "Flight: TP 204 · JFK → LIS · 2026-12-04 18:30 → 2026-12-05 06:40" to "Flight number, 3-letter airports, departure and arrival.",
    "Hotel: Memmo Alfama · Street 27, Lisbon · check-in 2026-12-05 · check-out 2026-12-09" to "Name, address, check-in and check-out (or \"3 nights\").",
    "## Day 1 – 2026-12-05 – Lisbon" to "Starts a day. The city helps find the right places.",
    "- 09:00 Belém Tower" to "A timed stop. Ranges work too: 10:30–12:00, 9am, 14h.",
    "- Quinta da Regaleira" to "An untimed stop, visited in the order listed.",
    "- 13:00 Lunch @ Pastéis de Belém" to "Activity @ Place: the part after @ is looked up on the map.",
    "- Óbidos Castle (Óbidos)" to "(City) at the end picks the right town for common names.",
    "- Note: buy a Lisboa Card" to "Kept as a note, not put on the map.",
    "> comment  or  // comment" to "Ignored by the app.",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatHelpSheet(onDismiss: () -> Unit, onGetTemplate: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState())) {
            Text("How to write a plan", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            FORMAT_RULES.forEach { (example, explanation) ->
                Text(example, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                Text(explanation, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 10.dp))
            }
            TextButton(onClick = onGetTemplate) { Text("Get a template") }
        }
    }
}
