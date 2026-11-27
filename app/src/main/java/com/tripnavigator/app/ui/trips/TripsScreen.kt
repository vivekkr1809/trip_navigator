package com.tripnavigator.app.ui.trips

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tripnavigator.app.data.db.EnrichStatus
import com.tripnavigator.app.data.db.TripEntity
import com.tripnavigator.app.importer.PlanLoader
import com.tripnavigator.app.ui.common.Format
import com.tripnavigator.app.ui.common.appViewModel
import com.tripnavigator.app.ui.template.TemplateExporter
import com.tripnavigator.app.ui.template.TemplateKind
import com.tripnavigator.app.ui.template.TemplateSheet
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsScreen(
    onOpenTrip: (Long) -> Unit,
    onReview: () -> Unit,
    onSettings: () -> Unit,
) {
    val vm = appViewModel { TripsViewModel(it.repository, it.planLoader, it.importSession) }
    val trips by vm.trips.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showTemplates by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri, onReview)
    }
    val openPicker = { pick.launch(PlanLoader.PICKER_MIME_TYPES) }

    LaunchedEffect(error) {
        error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trip Navigator") },
                actions = {
                    IconButton(onClick = { showTemplates = true }) { Icon(Icons.Filled.Description, "Get a template") }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "Settings") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Write a plan in the app") },
                            leadingIcon = { Icon(Icons.Filled.Edit, null) },
                            onClick = {
                                menu = false
                                vm.startFromText(TemplateExporter(context).text(TemplateKind.BLANK), onReview)
                            },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (!trips.isNullOrEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = openPicker,
                    icon = { Icon(Icons.Filled.FileOpen, null) },
                    text = { Text("Import plan") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val list = trips
            when {
                list == null || loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                list.isEmpty() -> EmptyState(onImport = openPicker, onTemplate = { showTemplates = true })
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(list, key = { it.id }) { TripCard(it, onClick = { onOpenTrip(it.id) }) }
                }
            }
        }
    }

    if (showTemplates) {
        TemplateSheet(
            onDismiss = { showTemplates = false },
            onEditInApp = { text -> showTemplates = false; vm.startFromText(text, onReview) },
        )
    }
}

@Composable
private fun EmptyState(onImport: () -> Unit, onTemplate: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Luggage, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Plan once, navigate offline", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            "Write your trip (flights, hotels and the places you want to see) in a .txt, .md or Word file, " +
                "then import it. You get a day-by-day plan with maps, drive times, photos and fun facts, all " +
                "saved on your phone.",
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.FileOpen, null)
            Text("  Import a plan")
        }
        OutlinedButton(onClick = onTemplate, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Description, null)
            Text("  Get a template")
        }
    }
}

@Composable
private fun TripCard(trip: TripEntity, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text(trip.title, style = MaterialTheme.typography.titleLarge)
            Format.dateRange(trip.startDate, trip.endDate)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            StatusRow(trip)
        }
    }
}

@Composable
private fun StatusRow(trip: TripEntity) {
    val (icon, text) = when (EnrichStatus.valueOf(trip.enrichStatus)) {
        EnrichStatus.DONE -> Icons.Filled.CheckCircle to "Ready offline"
        EnrichStatus.RUNNING -> Icons.Filled.CloudDownload to "Fetching places and photos…"
        EnrichStatus.PENDING -> Icons.Filled.CloudDownload to "Waiting for internet"
        EnrichStatus.PARTIAL -> Icons.Filled.CheckCircle to "Ready offline (some details missing)"
        EnrichStatus.FAILED -> Icons.Filled.Warning to "Couldn't fetch details"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium)
    }
}
