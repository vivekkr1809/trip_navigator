package com.tripnavigator.app.ui.trip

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.tripnavigator.app.container
import com.tripnavigator.app.data.DayDetail
import com.tripnavigator.app.data.TripDetail
import com.tripnavigator.app.data.db.EnrichStatus
import com.tripnavigator.app.data.db.TripEntity
import com.tripnavigator.app.ui.common.Format
import com.tripnavigator.app.ui.common.appViewModel
import com.tripnavigator.parser.Legs
import com.tripnavigator.parser.StopKind

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripScreen(tripId: Long, onBack: () -> Unit, onOpenDay: (Long) -> Unit, onEditPlan: () -> Unit) {
    val vm = tripViewModel(tripId)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(ui) { if (ui is TripUi.Missing) onBack() }
    val detail = (ui as? TripUi.Loaded)?.detail

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(detail?.trip?.title ?: "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { vm.refresh(force = false) }) { Icon(Icons.Filled.Refresh, "Fetch missing details") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Edit plan") }, leadingIcon = { Icon(Icons.Filled.Edit, null) },
                            onClick = { menu = false; vm.editPlan(onEditPlan) },
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh everything") }, leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                            onClick = { menu = false; vm.refresh(force = true) },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete trip") }, leadingIcon = { Icon(Icons.Filled.Delete, null) },
                            onClick = { menu = false; confirmDelete = true },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (detail == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { StatusCard(detail.trip, progress) }
                    if (detail.trip.notes.isNotBlank()) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    detail.trip.notes.lines().forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                                }
                            }
                        }
                    }
                    items(detail.days, key = { it.day.id }) { day -> DayCard(detail, day, onClick = { onOpenDay(day.day.id) }) }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this trip?") },
            text = { Text("Its plan, photos and drive times are removed from this phone.") },
            // Leaving the screen is handled once, when the trip disappears (TripUi.Missing above).
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun tripViewModel(tripId: Long): TripViewModel =
    appViewModel(key = "trip-$tripId") { TripViewModel(tripId, it.repository, it.scheduler, it.importSession) }

@Composable
private fun StatusCard(trip: TripEntity, progress: WorkProgress?) {
    val status = EnrichStatus.valueOf(trip.enrichStatus)
    if (status == EnrichStatus.DONE && progress?.running != true) {
        trip.enrichMessage?.let {
            Text(it.lineSequence().first(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val warn = status == EnrichStatus.FAILED || status == EnrichStatus.PARTIAL
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (warn) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (progress?.running == true) {
                Text(progress.label ?: "Fetching details…", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                if (progress.total > 0) {
                    LinearProgressIndicator(progress = { progress.done.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            } else {
                Row(verticalAlignment = Alignment.Top) {
                    if (warn) {
                        Icon(Icons.Filled.Warning, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(trip.enrichMessage ?: "Waiting to fetch details", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun DayCard(detail: TripDetail, day: DayDetail, onClick: () -> Unit) {
    val context = LocalContext.current
    val stops = day.stops
    val places = stops.count { it.kind == StopKind.PLACE.name }
    val driveSeconds = Legs.drivingPairs(stops, { StopKind.valueOf(it.kind) }, { it.placeKey })
        .sumOf { (a, b) -> detail.legs[stops[a].placeKey!! to stops[b].placeKey!!]?.durationSec ?: 0L }
    val hotel = stops.lastOrNull { it.kind == StopKind.HOTEL_END.name }
    val photo = stops.firstNotNullOfOrNull { s -> s.placeKey?.takeIf { s.kind == StopKind.PLACE.name }?.let { detail.photos[it]?.firstOrNull() } }

    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (photo != null) {
                AsyncImage(
                    model = context.container.photoStore.resolve(photo.localPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(Format.dayTitle(day.day), style = MaterialTheme.typography.titleMedium)
                if (day.day.title.isNotBlank() && day.day.title != Format.dayLabel(day.day)) {
                    Text(day.day.title, style = MaterialTheme.typography.bodyMedium)
                }
                val flights = stops.count { it.kind == StopKind.FLIGHT_DEPARTURE.name }
                val summary = buildList {
                    if (flights > 0) add(stops.filter { it.kind == StopKind.FLIGHT_DEPARTURE.name }.joinToString(", ") { it.detail ?: it.label })
                    if (places > 0) add("$places stops")
                    if (driveSeconds > 0) add("${Format.duration(driveSeconds)} driving")
                }.joinToString(" · ")
                if (summary.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (driveSeconds > 0) Icon(Icons.Filled.DirectionsCar, null, Modifier.size(14.dp))
                        Text(" $summary", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                hotel?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Hotel, null, Modifier.size(14.dp))
                        Text(" ${it.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
