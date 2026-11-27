package com.tripnavigator.app.ui.place

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.tripnavigator.app.container
import com.tripnavigator.app.data.MapsLinks
import com.tripnavigator.app.data.db.PhotoEntity
import com.tripnavigator.app.ui.common.openUri
import com.tripnavigator.app.ui.trip.TripUi
import com.tripnavigator.app.ui.trip.tripViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceScreen(tripId: Long, stopId: Long, onBack: () -> Unit) {
    val vm = tripViewModel(tripId)
    val ui by vm.ui.collectAsStateWithLifecycle()
    val detail = (ui as? TripUi.Loaded)?.detail
    val stop = detail?.days?.flatMap { it.stops }?.firstOrNull { it.id == stopId }
    val place = stop?.placeKey?.let { detail.places[it] }
    val photos = stop?.placeKey?.let { detail.photos[it] }.orEmpty()
    val context = LocalContext.current
    var showIntro by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stop?.label ?: "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        if (stop == null) {
            Box(Modifier.fillMaxSize().padding(padding)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            if (photos.isNotEmpty()) PhotoPager(photos)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(place?.name ?: stop.label, style = MaterialTheme.typography.headlineSmall)
                (place?.address ?: stop.detail)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                place?.description?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }

                if (stop.query != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { context.openUri(MapsLinks.directions(null, null, stop.query, place, navigate = true)) }) {
                            Icon(Icons.Filled.Navigation, null, Modifier.size(18.dp))
                            Text(" Navigate")
                        }
                        OutlinedButton(onClick = { context.openUri(MapsLinks.place(stop.query, place)) }) {
                            Icon(Icons.Filled.Map, null, Modifier.size(18.dp))
                            Text(" Map")
                        }
                    }
                }

                place?.summary?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }

                val facts = place?.funFacts?.lines()?.filter { it.isNotBlank() }.orEmpty()
                if (facts.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lightbulb, null, tint = MaterialTheme.colorScheme.tertiary)
                        Text(" Fun facts", style = MaterialTheme.typography.titleMedium)
                    }
                    facts.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium) }
                }

                place?.intro?.takeIf { it.length > (place.summary?.length ?: 0) + 40 }?.let { intro ->
                    TextButton(onClick = { showIntro = !showIntro }) { Text(if (showIntro) "Show less" else "Read more") }
                    if (showIntro) Text(intro, style = MaterialTheme.typography.bodyMedium)
                }

                place?.wikiUrl?.let { url ->
                    TextButton(onClick = { context.openUri(Uri.parse(url)) }) {
                        Text("Wikipedia: ${place.wikiTitle} ")
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(16.dp))
                    }
                }
                if (place != null && place.summary == null && place.wikiFetchedAt != null) {
                    Text("No Wikipedia article found for this place.", style = MaterialTheme.typography.bodySmall)
                }

                stop.sourceLine?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("From your plan", style = MaterialTheme.typography.labelMedium)
                    Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Text and photos: Wikipedia and Wikimedia Commons contributors (CC BY-SA unless noted). " +
                        "Locations and drive times: Google.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoPager(photos: List<PhotoEntity>) {
    val context = LocalContext.current
    val pager = rememberPagerState { photos.size }
    Box {
        HorizontalPager(state = pager) { page ->
            val photo = photos[page]
            Box {
                AsyncImage(
                    model = context.container.photoStore.resolve(photo.localPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                )
                val credit = listOfNotNull(photo.author, photo.license).joinToString(" · ")
                Text(
                    "${page + 1}/${photos.size}  ${if (credit.isNotBlank()) "Photo: $credit" else "Wikimedia Commons"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .clickable(enabled = photo.pageUrl != null) { photo.pageUrl?.let { context.openUri(Uri.parse(it)) } },
                )
            }
        }
    }
}
