package com.tripnavigator.app.ui.common

import com.tripnavigator.app.data.db.DayEntity
import com.tripnavigator.app.data.db.StopEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object Format {
    private val dayFormat = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
    private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
    private val full = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

    fun date(iso: String?): String? = iso?.let { LocalDate.parse(it).format(dayFormat) }

    fun dateRange(startIso: String?, endIso: String?): String? {
        val start = startIso?.let(LocalDate::parse) ?: return null
        val end = endIso?.let(LocalDate::parse) ?: start
        return when {
            start == end -> start.format(full)
            start.year == end.year && start.month == end.month ->
                "${start.format(monthDay)} – ${end.dayOfMonth}, ${end.year}"
            start.year == end.year -> "${start.format(monthDay)} – ${end.format(monthDay)}, ${end.year}"
            else -> "${start.format(full)} – ${end.format(full)}"
        }
    }

    fun duration(seconds: Long): String {
        val minutes = (seconds + 30) / 60
        return when {
            minutes < 1 -> "< 1 min"
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0L -> "${minutes / 60} h"
            else -> "${minutes / 60} h ${minutes % 60} min"
        }
    }

    private val milesCountries = setOf("US", "GB", "LR", "MM")

    fun distance(meters: Long, locale: Locale = Locale.getDefault()): String =
        if (locale.country in milesCountries) {
            val miles = meters / 1609.344
            if (miles < 10) "%.1f mi".format(miles) else "${miles.toInt()} mi"
        } else {
            val km = meters / 1000.0
            if (km < 10) "%.1f km".format(km) else "${km.toInt()} km"
        }

    fun dayLabel(day: DayEntity): String = day.number?.let { "Day $it" } ?: "Travel day"

    fun dayTitle(day: DayEntity): String =
        listOfNotNull(dayLabel(day), date(day.date)).joinToString(" · ")

    fun timeRange(stop: StopEntity): String? = when {
        stop.time != null && stop.endTime != null -> "${stop.time}–${stop.endTime}"
        else -> stop.time
    }

    /** Minutes between the end of one stop and the start of the next, if both are scheduled. */
    fun gapMinutes(from: StopEntity, to: StopEntity): Long? {
        val end = (from.endTime ?: from.time)?.let(LocalTime::parse) ?: return null
        val start = to.time?.let(LocalTime::parse) ?: return null
        val gap = java.time.Duration.between(end, start).toMinutes()
        return gap.takeIf { it >= 0 }
    }
}
