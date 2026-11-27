package com.tripnavigator.app.ui.trip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.tripnavigator.app.data.TripDetail
import com.tripnavigator.app.data.TripRepository
import com.tripnavigator.app.data.enrich.EnrichScheduler
import com.tripnavigator.app.data.enrich.EnrichTripWorker
import com.tripnavigator.app.importer.ImportSession
import com.tripnavigator.app.importer.PendingPlan
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lookup progress from the background worker, for the trip screen's status card. */
data class WorkProgress(val running: Boolean, val done: Int, val total: Int, val label: String?)

sealed interface TripUi {
    data object Loading : TripUi
    data object Missing : TripUi
    data class Loaded(val detail: TripDetail) : TripUi
}

/** Shared by the trip, day and place screens: all read the same local trip data. */
class TripViewModel(
    private val tripId: Long,
    private val repository: TripRepository,
    scheduler: EnrichScheduler,
    private val session: ImportSession,
) : ViewModel() {
    val ui: StateFlow<TripUi> = repository.observeTrip(tripId)
        .map { if (it == null) TripUi.Missing else TripUi.Loaded(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripUi.Loading)

    val progress: StateFlow<WorkProgress?> = scheduler.observe(tripId).map { info ->
        info ?: return@map null
        val p = info.progress
        WorkProgress(
            running = info.state == WorkInfo.State.RUNNING,
            done = p.getInt(EnrichTripWorker.KEY_DONE, 0),
            total = p.getInt(EnrichTripWorker.KEY_TOTAL, 0),
            label = p.getString(EnrichTripWorker.KEY_LABEL),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refresh(force: Boolean) = repository.refresh(tripId, force)

    fun delete() {
        viewModelScope.launch { repository.deleteTrip(tripId) }
    }

    fun editPlan(onReady: () -> Unit) {
        viewModelScope.launch {
            val trip = repository.getTrip(tripId) ?: return@launch
            session.start(PendingPlan(trip.sourceText, trip.sourceName, tripId))
            onReady()
        }
    }
}
