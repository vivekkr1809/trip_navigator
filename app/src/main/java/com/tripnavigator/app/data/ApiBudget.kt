package com.tripnavigator.app.data

import com.tripnavigator.app.data.db.UsageDao
import java.time.YearMonth

/** The billable API calls the app makes, with Google's free monthly calls per SKU (since March 2025). */
enum class ApiSku(val label: String, val freeMonthlyCalls: Int?, val isGoogle: Boolean) {
    PLACES_TEXT_SEARCH("Places API · Text Search (Pro)", 5_000, true),
    ROUTES_COMPUTE("Routes API · Compute Routes (Essentials)", 10_000, true),
    WIKIPEDIA("Wikipedia & Wikimedia Commons (free)", null, false),
}

/**
 * Counts calls per SKU per calendar month on the device and refuses Google calls once the
 * user's monthly limit is reached, so a bug or a huge plan can't run up a bill.
 */
class ApiBudget(
    private val dao: UsageDao,
    private val monthlyLimit: suspend () -> Int,
    private val month: () -> YearMonth = { YearMonth.now() },
) {
    /** Records one call and returns true, or returns false (recording nothing) if over the limit. */
    suspend fun tryAcquire(sku: ApiSku): Boolean {
        val m = month().toString()
        if (sku.isGoogle) {
            val used = dao.count(m, sku.name) ?: 0
            if (used >= monthlyLimit()) return false
        }
        dao.ensureRow(m, sku.name)
        dao.incrementExisting(m, sku.name)
        return true
    }

    fun currentMonth(): String = month().toString()
}
