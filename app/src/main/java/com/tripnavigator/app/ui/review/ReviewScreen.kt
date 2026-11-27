package com.tripnavigator.app.ui.review

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tripnavigator.app.ui.common.appViewModel
import com.tripnavigator.app.ui.common.stopIcon
import com.tripnavigator.app.ui.template.FormatHelpSheet
import com.tripnavigator.app.ui.template.TemplateSheet
import com.tripnavigator.parser.ItineraryDay
import com.tripnavigator.parser.StopKind
import com.tripnavigator.parser.model.ParseIssue
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val vm = appViewModel { ReviewViewModel(it.importSession, it.repository, it.settings) }
    val text by vm.text.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var help by rememberSaveable { mutableStateOf(false) }
    var templates by rememberSaveable { mutableStateOf(false) }

    // Ask once for notifications so lookup progress can be shown; saving works either way.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        vm.save(onSaved)
    }
    val save = {
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.save(onSaved)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (vm.editingTripId != null) "Edit plan" else "Review plan") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { help = true }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, "Format help") }
                    TextButton(onClick = save, enabled = result != null && !saving && text.isNotBlank()) { Text("Save") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Preview") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Plan text") })
            }
            if (saving) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CircularProgressIndicator()
                }
            } else if (tab == 0) {
                Preview(result, onFix = { tab = 1 }, onSave = save)
            } else {
                OutlinedTextField(
                    value = text,
                    onValueChange = vm::onTextChange,
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = MaterialTheme.typography.bodySmall.fontSize),
                    label = { Text(vm.sourceName ?: "Your plan") },
                    supportingText = {
                        val issues = result?.trip?.issues?.size ?: 0
                        Text(if (issues == 0) "Every line understood" else "$issues line(s) need a look. See Preview.")
                    },
                )
            }
        }
    }

    if (help) FormatHelpSheet(onDismiss = { help = false }, onGetTemplate = { help = false; templates = true })
    if (templates) {
        TemplateSheet(onDismiss = { templates = false }, onEditInApp = { t -> templates = false; vm.onTextChange(t); tab = 1 })
    }
}

@Composable
private fun Preview(result: ParseResult?, onFix: () -> Unit, onSave: () -> Unit) {
    if (result == null) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
        }
        return
    }
    val trip = result.trip
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(trip.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${trip.days.size} days · ${trip.days.sumOf { d -> d.items.count { it is com.tripnavigator.parser.model.ParsedPlace } }} places · " +
                            "${trip.flights.size} flights · ${trip.hotels.size} hotels",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    trip.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) { Text("Save trip") }
                }
            }
        }
        item { IssuesCard(trip.issues, onFix) }
        items(result.itinerary) { DayPreview(it) }
    }
}

@Composable
private fun IssuesCard(issues: List<ParseIssue>, onFix: () -> Unit) {
    if (issues.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Every line was understood.")
        }
        return
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null)
                Spacer(Modifier.width(8.dp))
                Text("${issues.size} line(s) need a look", style = MaterialTheme.typography.titleMedium)
            }
            Text("The app made a best guess. You can save as is, or fix the lines in Plan text.", style = MaterialTheme.typography.bodySmall)
            issues.forEach { issue ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Line ${issue.line.number}: ${issue.message}", style = MaterialTheme.typography.bodyMedium)
                Text(issue.line.text.trim(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                Text(issue.hint, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onFix) { Text("Edit plan text") }
        }
    }
}

private val dayFormat = DateTimeFormatter.ofPattern("EEE, MMM d")

@Composable
private fun DayPreview(day: ItineraryDay) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                listOfNotNull(
                    day.number?.let { "Day $it" } ?: "Travel day",
                    day.date?.format(dayFormat),
                    day.title.takeIf { it.isNotBlank() && day.number != null },
                ).joinToString(" · "),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            day.stops.forEach { stop ->
                Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stop.time?.toString() ?: "",
                        Modifier.width(48.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Icon(stopIcon(stop.kind), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            stop.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = if (stop.kind == StopKind.NOTE) FontStyle.Italic else FontStyle.Normal,
                        )
                        val sub = when {
                            stop.detail != null -> stop.detail
                            stop.query != null && stop.query != stop.label -> "@ ${stop.query}"
                            else -> null
                        }
                        sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}
