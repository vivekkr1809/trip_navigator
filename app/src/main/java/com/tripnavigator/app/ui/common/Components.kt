package com.tripnavigator.app.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.FlightLand
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.Place
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tripnavigator.app.AppContainer
import com.tripnavigator.app.container
import com.tripnavigator.parser.StopKind

/** A ViewModel built from the app's hand-wired dependencies. */
@Composable
inline fun <reified VM : ViewModel> appViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = LocalContext.current.container
    return viewModel(key = key) { create(container) }
}

fun stopIcon(kind: String): ImageVector = when (runCatching { StopKind.valueOf(kind) }.getOrNull()) {
    StopKind.HOTEL_START, StopKind.HOTEL_END -> Icons.Filled.Hotel
    StopKind.FLIGHT_DEPARTURE -> Icons.Filled.FlightTakeoff
    StopKind.FLIGHT_ARRIVAL -> Icons.Filled.FlightLand
    StopKind.NOTE -> Icons.AutoMirrored.Filled.Notes
    else -> Icons.Filled.Place
}

fun stopIcon(kind: StopKind): ImageVector = stopIcon(kind.name)

fun Context.openUri(uri: Uri) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}
