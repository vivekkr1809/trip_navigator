package com.tripnavigator.app.ui.trips

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripnavigator.app.data.TripRepository
import com.tripnavigator.app.data.db.TripEntity
import com.tripnavigator.app.importer.ImportSession
import com.tripnavigator.app.importer.PendingPlan
import com.tripnavigator.app.importer.PlanLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TripsViewModel(
    repository: TripRepository,
    private val loader: PlanLoader,
    private val session: ImportSession,
) : ViewModel() {
    val trips: StateFlow<List<TripEntity>?> =
        repository.observeTrips().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    fun import(uri: Uri, onReady: () -> Unit) {
        viewModelScope.launch {
            _loading.value = true
            runCatching { loader.load(uri) }
                .onSuccess { session.start(it); onReady() }
                .onFailure { _error.value = it.message ?: "Couldn't read the file" }
            _loading.value = false
        }
    }

    fun startFromText(text: String, onReady: () -> Unit) {
        session.start(PendingPlan(text = text, sourceName = null))
        onReady()
    }

    fun clearError() {
        _error.value = null
    }
}
