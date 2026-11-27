package com.tripnavigator.app.ui.day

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.tripnavigator.app.container
import com.tripnavigator.app.data.DayDetail
import com.tripnavigator.app.data.MapsLinks
import com.tripnavigator.app.data.TripDetail
import com.tripnavigator.app.data.db.LegEntity
import com.tripnavigator.app.data.db.LookupStatus
import com.tripnavigator.app.data.db.PlaceEntity
import com.tripnavigator.app.data.db.StopEntity
import com.tripnavigator.app.data.enrich.Enricher
import com.tripnavigator.app.ui.common.Format
import com.tripnavigator.app.ui.common.openUri
import com.tripnavigator.app.ui.common.stopIcon
import com.tripnavigator.app.ui.trip.TripUi
import com.tripnavigator.app.ui.trip.tripViewModel
import com.tripnavigator.parser.Legs
import com.tripnavigator.parser.StopKind

/** The day's timeline: each stop with photo, time and facts, and the drive between stops. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayScreen(tripId: Long, dayId: Long, onBack: () -> Unit, onOpenDay: (Long) -> Unit, onOpenStop: (Long) -> Unit) {
    val vm = tripViewModel(tripId)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val detail = (ui as? TripUi.Loaded)?.detail
    val index = detail?.days?.indexOfFirst { it.day.id == dayId } ?: -1
    val day = detail?.days?.getOrNull(index)
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(day?.let { Format.dayTitle(it.day) } ?: "")
                        day?.day?.title?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (detail != null && day != null) {
                        val route = MapsLinks.dayRoute(
                            day.stops.filter { it.placeKey != null }.map { it.query!! to detail.places[it.placeKey] },
                        )
                        if (route != null) IconButton(onClick = { context.openUri(route) }) { Icon(Icons.Filled.Map, "Whole day in Maps") }
                        IconButton(onClick = { detail.days.getOrNull(index - 1)?.let { onOpenDay(it.day.id) } }, enabled = index > 0) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day")
                        }
                        IconButton(
                            onClick = { detail.days.getOrNull(index + 1)?.let { onOpenDay(it.day.id) } },
                            enabled = index < detail.days.size - 1,
                        ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day") }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (detail == null || day == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                Timeline(detail, day, onOpenStop)
            }
        }
    }
}

@Composable
private fun Timeline(detail: TripDetail, day: DayDetail, onOpenStop: (Long) -> Unit) {
    val stops = day.stops
    // The leg that ends at stop index b.
    val legInto: Map<Int, Pair<Int, Int>> = Legs.drivingPairs(stops, { StopKind.valueOf(it.kind) }, { it.placeKey })
        .associateBy { it.second }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (stops.isEmpty()) item { Text("Nothing planned for this day.") }
        stops.forEachIndexed { i, stop ->
            legInto[i]?.let { (a, b) ->
                item(key = "leg-${stops[a].id}-${stops[b].id}") {
                    LegRow(detail, stops[a], stops[b])
                }
            }
            item(key = "stop-${stop.id}") {
                if (stop.kind == StopKind.NOTE.name) {
                    NoteRow(stop)
                } else {
                    StopCard(
                        stop = stop,
                        place = stop.placeKey?.let { detail.places[it] },
                        photo = stop.placeKey?.let { detail.photos[it]?.firstOrNull()?.localPath },
                        onOpen = { onOpenStop(stop.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteRow(stop: StopEntity) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stop.time ?: "", Modifier.width(56.dp), style = MaterialTheme.typography.labelLarge)
        Icon(stopIcon(stop.kind), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(8.dp))
        Text(stop.label, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StopCard(stop: StopEntity, place: PlaceEntity?, photo: String?, onOpen: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(56.dp).padding(top = 12.dp)) {
            Text(stop.time ?: "", style = MaterialTheme.typography.labelLarge)
            stop.endTime?.let {
                Text("–$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Card(Modifier.weight(1f).clickable(onClick = onOpen)) {
            if (photo != null) {
                AsyncImage(
                    model = context.container.photoStore.resolve(photo),
                    contentDescription = stop.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                )
            }
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(stopIcon(stop.kind), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(stop.label, style = MaterialTheme.typography.titleMedium)
                }
                val sub = stop.detail
                    ?: place?.name?.takeIf { !it.equals(stop.label, ignoreCase = true) }
                    ?: stop.query?.takeIf { it != stop.label }
                sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                place?.description?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                place?.summary?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                }
                if (place?.status == LookupStatus.NOT_FOUND.name && place.lat == null) {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                        Text(
                            " Not found on the map. Check the spelling, or add \"(City)\" in your plan.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (stop.query != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { context.openUri(MapsLinks.directions(null, null, stop.query, place, navigate = true)) }) {
                            Icon(Icons.Filled.Navigation, null, Modifier.size(18.dp))
                            Text(" Navigate")
                        }
                        TextButton(onClick = { context.openUri(MapsLinks.place(stop.query, place)) }) {
                            Icon(Icons.Filled.Map, null, Modifier.size(18.dp))
                            Text(" Map")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegRow(detail: TripDetail, from: StopEntity, to: StopEntity) {
    val context = LocalContext.current
    val fromPlace = detail.places[from.placeKey]
    val toPlace = detail.places[to.placeKey]
    val leg: LegEntity? = detail.legs[from.placeKey!! to to.placeKey!!]
    val text = when {
        leg?.status == Enricher.LEG_OK && leg.durationSec != null ->
            "${Format.duration(leg.durationSec)} · ${Format.distance(leg.distanceM ?: 0)}"
        leg?.status == Enricher.LEG_NO_ROUTE -> "No driving route"
        else -> "Drive time not fetched yet"
    }
    val gap = Format.gapMinutes(from, to)
    val tight = gap != null && leg?.durationSec != null && leg.durationSec / 60 > gap

    Row(Modifier.fillMaxWidth().padding(start = 56.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        AssistChip(
            onClick = { context.openUri(MapsLinks.directions(from.query, fromPlace, to.query!!, toPlace)) },
            label = { Text(text) },
            leadingIcon = { Icon(Icons.Filled.DirectionsCar, null, Modifier.size(18.dp)) },
        )
        if (tight) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Warning, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
            Text(" only $gap min between stops", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
    }
}
