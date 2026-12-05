package com.focusflight.core.data

import android.content.Context
import java.util.Calendar
import java.util.TimeZone

/**
 * Demo history inserted on first launch so Stats / Archive have something to show (Settings →
 * "Clear sample flights" removes it). Dates are relative to the install day; the three tickets match
 * the reference boards (KOW→LLF yesterday, a canceled hop to YIC, an older canceled one).
 */
object SampleData {
    private const val PREF = "ff_seed"

    fun flights(now: Long, catalog: AirportCatalog, tz: TimeZone = TimeZone.getDefault()): List<Flight> {
        fun a(i: String) = catalog.get(i) ?: AirportCatalog.FALLBACK.first { it.iata == i }
        fun at(daysAgo: Int, hour: Int, minute: Int): Long = Calendar.getInstance(tz).apply {
            timeInMillis = now; add(Calendar.DAY_OF_YEAR, -daysAgo)
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        fun f(from: String, to: String, seat: String, daysAgo: Int, h: Int, m: Int, status: FlightStatus, focusedFrac: Double, scenario: String): Flight {
            val o = a(from); val d = a(to)
            val km = Geo.distanceKm(o.lat, o.lon, d.lat, d.lon)
            val mins = Geo.minutesFor(km)
            val start = at(daysAgo, h, m)
            val focused = (mins * 60 * focusedFrac).toInt()
            return Flight(0, o, d, seat, "Economy", mins, focused, km.toInt(), start, start + focused * 1000L, status, scenario)
        }
        return listOf(
            f("KOW", "LLF", "19D", 1, 20, 12, FlightStatus.COMPLETED, 1.0, "阅读"),
            f("KOW", "YIC", "17A", 96, 21, 3, FlightStatus.CANCELED, 0.35, "工作"),
            f("KOW", "HCZ", "18G", 216, 9, 40, FlightStatus.CANCELED, 0.5, "学习"),
        )
    }

    suspend fun seedIfFirstRun(context: Context, repo: RoomFlightRepository, catalog: AirportCatalog) {
        val sp = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        if (sp.getBoolean("seeded", false)) return
        if (repo.count() == 0) {
            flights(System.currentTimeMillis(), catalog).forEach { repo.recordSample(it) }
            repo.rebuild()
        }
        sp.edit().putBoolean("seeded", true).apply()
    }
}
