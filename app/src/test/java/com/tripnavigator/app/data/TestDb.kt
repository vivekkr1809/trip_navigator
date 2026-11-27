package com.tripnavigator.app.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tripnavigator.app.data.db.AppDatabase
import com.tripnavigator.app.data.enrich.EnrichQueue
import java.io.File

fun inMemoryDb(): AppDatabase =
    Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()

class FakeQueue : EnrichQueue {
    val enqueued = mutableListOf<Pair<Long, Boolean>>()
    override fun enqueue(tripId: Long, force: Boolean) { enqueued += tripId to force }
    override fun cancel(tripId: Long) {}
}

fun templateText(name: String = "trip-template.md"): String =
    File(System.getProperty("templatesDir") ?: error("templatesDir not set"), name).readText()
