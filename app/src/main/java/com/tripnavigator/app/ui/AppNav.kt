package com.tripnavigator.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.tripnavigator.app.ui.day.DayScreen
import com.tripnavigator.app.ui.place.PlaceScreen
import com.tripnavigator.app.ui.review.ReviewScreen
import com.tripnavigator.app.ui.settings.SettingsScreen
import com.tripnavigator.app.ui.trip.TripScreen
import com.tripnavigator.app.ui.trips.TripsScreen
import kotlinx.serialization.Serializable

@Serializable object TripsRoute
@Serializable object ReviewRoute
@Serializable object SettingsRoute
@Serializable data class TripRoute(val tripId: Long)
@Serializable data class DayRoute(val tripId: Long, val dayId: Long)
@Serializable data class PlaceRoute(val tripId: Long, val stopId: Long)

/** Something outside the app asked us to show a screen (a shared file, a notification tap). */
sealed interface ExternalRequest {
    data object Review : ExternalRequest
    data class Trip(val tripId: Long) : ExternalRequest
}

@Composable
fun AppNav(request: ExternalRequest?, onRequestHandled: () -> Unit) {
    val nav = rememberNavController()

    LaunchedEffect(request) {
        when (request) {
            ExternalRequest.Review -> nav.navigate(ReviewRoute) { launchSingleTop = true }
            is ExternalRequest.Trip -> nav.navigate(TripRoute(request.tripId)) { launchSingleTop = true }
            null -> return@LaunchedEffect
        }
        onRequestHandled()
    }

    NavHost(navController = nav, startDestination = TripsRoute) {
        composable<TripsRoute> {
            TripsScreen(
                onOpenTrip = { nav.navigate(TripRoute(it)) },
                onReview = { nav.navigate(ReviewRoute) },
                onSettings = { nav.navigate(SettingsRoute) },
            )
        }
        composable<ReviewRoute> {
            ReviewScreen(
                onBack = { nav.popBackStack() },
                onSaved = { tripId ->
                    nav.navigate(TripRoute(tripId)) {
                        popUpTo<TripsRoute>()
                        launchSingleTop = true
                    }
                },
            )
        }
        composable<TripRoute> { entry ->
            val route = entry.toRoute<TripRoute>()
            TripScreen(
                tripId = route.tripId,
                onBack = { if (!nav.popBackStack()) nav.navigate(TripsRoute) },
                onOpenDay = { nav.navigate(DayRoute(route.tripId, it)) },
                onEditPlan = { nav.navigate(ReviewRoute) },
            )
        }
        composable<DayRoute> { entry ->
            val route = entry.toRoute<DayRoute>()
            DayScreen(
                tripId = route.tripId,
                dayId = route.dayId,
                onBack = { nav.popBackStack() },
                onOpenDay = { dayId ->
                    nav.navigate(DayRoute(route.tripId, dayId)) {
                        popUpTo<DayRoute> { inclusive = true }
                    }
                },
                onOpenStop = { nav.navigate(PlaceRoute(route.tripId, it)) },
            )
        }
        composable<PlaceRoute> { entry ->
            val route = entry.toRoute<PlaceRoute>()
            PlaceScreen(route.tripId, route.stopId, onBack = { nav.popBackStack() })
        }
        composable<SettingsRoute> { SettingsScreen(onBack = { nav.popBackStack() }) }
    }
}
