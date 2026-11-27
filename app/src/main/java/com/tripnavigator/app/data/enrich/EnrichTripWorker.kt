package com.tripnavigator.app.data.enrich

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tripnavigator.app.TripNavigatorApp
import com.tripnavigator.app.data.db.EnrichStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

/** Runs [Enricher] for one trip in the background, when the device is online. */
class EnrichTripWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as TripNavigatorApp).container
        val trips = container.db.trips()
        val tripId = inputData.getLong(KEY_TRIP_ID, -1)
        val force = inputData.getBoolean(KEY_FORCE, false)
        val trip = trips.getTrip(tripId) ?: return Result.success()
        val notifier = EnrichNotifier(applicationContext)

        trips.setEnrichStatus(tripId, EnrichStatus.RUNNING.name, "Starting…", null)
        return try {
            var lastStatusWrite = 0L
            val result = container.enricher.enrich(tripId, force) { p ->
                setProgress(workDataOf(KEY_DONE to p.done, KEY_TOTAL to p.total, KEY_LABEL to p.label))
                notifier.progress(tripId, trip.title, p)
                val now = System.currentTimeMillis()
                if (now - lastStatusWrite > 1_000) {
                    lastStatusWrite = now
                    trips.setEnrichStatus(tripId, EnrichStatus.RUNNING.name, p.label, null)
                }
            }
            trips.setEnrichStatus(tripId, result.status.name, result.message(), System.currentTimeMillis())
            notifier.done(tripId, trip.title, result.message().lineSequence().first())
            if (result.networkErrors > 0 && runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
        } catch (e: CancellationException) {
            trips.setEnrichStatus(tripId, EnrichStatus.PARTIAL.name, "Stopped. Tap Refresh to continue.", null)
            notifier.cancel(tripId)
            throw e
        } catch (e: Exception) {
            trips.setEnrichStatus(tripId, EnrichStatus.FAILED.name, "Couldn't fetch trip details: ${e.message}", null)
            notifier.cancel(tripId)
            Result.failure()
        }
    }

    companion object {
        const val KEY_TRIP_ID = "tripId"
        const val KEY_FORCE = "force"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_LABEL = "label"
        private const val MAX_RETRIES = 2
    }
}

/** Where trips go to be enriched in the background. */
interface EnrichQueue {
    fun enqueue(tripId: Long, force: Boolean = false)
    fun cancel(tripId: Long)
}

class EnrichScheduler(private val context: Context) : EnrichQueue {
    private val workManager get() = WorkManager.getInstance(context)

    override fun enqueue(tripId: Long, force: Boolean) {
        val request = OneTimeWorkRequestBuilder<EnrichTripWorker>()
            .setInputData(workDataOf(EnrichTripWorker.KEY_TRIP_ID to tripId, EnrichTripWorker.KEY_FORCE to force))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(name(tripId), ExistingWorkPolicy.REPLACE, request)
    }

    override fun cancel(tripId: Long) {
        workManager.cancelUniqueWork(name(tripId))
    }

    fun observe(tripId: Long): Flow<WorkInfo?> =
        workManager.getWorkInfosForUniqueWorkFlow(name(tripId)).map { it.firstOrNull() }

    private fun name(tripId: Long) = "enrich-$tripId"
}
