package com.tripnavigator.app.data.enrich

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tripnavigator.app.MainActivity
import com.tripnavigator.app.R

/** Shows lookup progress in a notification, if the user allowed notifications. */
class EnrichNotifier(private val context: Context) {

    fun progress(tripId: Long, title: String, p: EnrichProgress) = notify(tripId) {
        setContentTitle("Preparing $title")
            .setContentText(p.label)
            .setProgress(p.total, p.done, p.total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
    }

    fun done(tripId: Long, title: String, summary: String) = notify(tripId) {
        setContentTitle("$title is ready offline")
            .setContentText(summary)
            .setAutoCancel(true)
    }

    fun cancel(tripId: Long) = NotificationManagerCompat.from(context).cancel(tripId.toInt())

    private fun notify(tripId: Long, build: NotificationCompat.Builder.() -> NotificationCompat.Builder) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val open = PendingIntent.getActivity(
            context, tripId.toInt(),
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TRIP_ID, tripId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(tripId.toInt(), notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    companion object {
        const val CHANNEL_ID = "trip_lookups"

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL_ID, "Trip lookups", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress while the app fetches places, photos and drive times for a trip"
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
