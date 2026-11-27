package com.tripnavigator.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripnavigator.app.data.ApiBudget
import com.tripnavigator.app.data.TripRepository
import com.tripnavigator.app.data.db.ApiUsageEntity
import com.tripnavigator.app.data.db.UsageDao
import com.tripnavigator.app.data.settings.AppSettings
import com.tripnavigator.app.data.settings.SettingsStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val store: SettingsStore,
    usage: UsageDao,
    budget: ApiBudget,
    private val repository: TripRepository,
) : ViewModel() {
    val settings: StateFlow<AppSettings?> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val month: String = budget.currentMonth()
    val usage: StateFlow<List<ApiUsageEntity>> =
        usage.observeMonth(month).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveKey(key: String) = viewModelScope.launch { store.setApiKey(key) }
    fun setLimit(limit: Int) = viewModelScope.launch { store.setMonthlyLimit(limit) }
    fun setDayFirst(value: Boolean) = viewModelScope.launch { store.setDayFirst(value) }
    fun clearPhotos() = viewModelScope.launch { repository.clearPhotoCache() }
}
