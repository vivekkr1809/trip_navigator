package com.tripnavigator.app.importer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A plan being imported or edited, shared between the screen that loads it and the review screen. */
data class PendingPlan(
    val text: String,
    val sourceName: String?,
    /** Set when editing an existing trip instead of creating a new one. */
    val tripId: Long? = null,
)

class ImportSession {
    private val _pending = MutableStateFlow<PendingPlan?>(null)
    val pending: StateFlow<PendingPlan?> = _pending.asStateFlow()

    fun start(plan: PendingPlan) {
        _pending.value = plan
    }

    fun clear() {
        _pending.value = null
    }
}
