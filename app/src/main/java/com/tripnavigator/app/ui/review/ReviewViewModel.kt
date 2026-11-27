package com.tripnavigator.app.ui.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tripnavigator.app.data.TripRepository
import com.tripnavigator.app.data.settings.SettingsStore
import com.tripnavigator.app.importer.ImportSession
import com.tripnavigator.parser.ItineraryBuilder
import com.tripnavigator.parser.ItineraryDay
import com.tripnavigator.parser.ParserOptions
import com.tripnavigator.parser.TripParser
import com.tripnavigator.parser.model.ParsedTrip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ParseResult(val trip: ParsedTrip, val itinerary: List<ItineraryDay>)

@OptIn(FlowPreview::class)
class ReviewViewModel(
    private val session: ImportSession,
    private val repository: TripRepository,
    settings: SettingsStore,
) : ViewModel() {
    private val pending = session.pending.value

    private val _text = MutableStateFlow(pending?.text.orEmpty())
    val text: StateFlow<String> = _text.asStateFlow()
    val sourceName: String? = pending?.sourceName
    val editingTripId: Long? = pending?.tripId

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    /** Re-parsed (off the main thread) a moment after the user stops typing. */
    val result: StateFlow<ParseResult?> = combine(_text.debounce(250), settings.settings.map { it.dayFirst }) { t, dayFirst ->
        val options = ParserOptions(
            defaultYear = LocalDate.now().year,
            dayFirst = dayFirst,
            fallbackTitle = sourceName?.substringBeforeLast('.')?.ifBlank { null } ?: "My Trip",
        )
        val trip = TripParser(options).parse(t)
        ParseResult(trip, ItineraryBuilder.build(trip))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun onTextChange(value: String) {
        _text.value = value
    }

    fun save(onSaved: (Long) -> Unit) {
        val parsed = result.value?.trip ?: return
        viewModelScope.launch {
            _saving.value = true
            val id = repository.saveTrip(parsed, _text.value, sourceName, editingTripId)
            session.clear()
            _saving.value = false
            onSaved(id)
        }
    }
}
