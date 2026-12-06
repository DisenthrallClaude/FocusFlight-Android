package com.focusflight.core.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class TimeRange(private val en: String, val days: Int) { Day("Day", 1), Week("Week", 7), Month("Month", 30), Year("Year", 365), All("All", 100_000);
    val label: String get() = tx(en) }

object DayMath {
    var zone: TimeZone = TimeZone.getDefault()

    fun startOfDay(ms: Long): Long = Calendar.getInstance(zone).apply {
        timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun addDays(ms: Long, d: Int): Long = Calendar.getInstance(zone).apply { timeInMillis = ms; add(Calendar.DAY_OF_YEAR, d) }.timeInMillis

    fun fmt(pattern: String, ms: Long): String = SimpleDateFormat(pattern, Locale.ENGLISH).apply { timeZone = zone }.format(ms)

    /** [start, end) of the range ending with (and including) the given day. */
    fun window(day: Long, range: TimeRange): Pair<Long, Long> {
        val end = addDays(startOfDay(day), 1)
        return if (range == TimeRange.All) 0L to Long.MAX_VALUE else addDays(end, -range.days) to end
    }

    fun minutes(flights: List<Flight>, from: Long, to: Long): Int =
        flights.filter { it.startedAt in from until to }.sumOf { it.focusedSeconds } / 60
}
