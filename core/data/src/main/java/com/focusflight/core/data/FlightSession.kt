package com.focusflight.core.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** Booking assembled across P5 → P8 before takeoff. */
data class Booking(
    val from: Airport,
    val to: Airport,
    val minutes: Int,
    val distanceKm: Int,
    val seat: String = "19D",
    val cabin: Cabin = Cabin.Economy,
    val scenario: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** Stylised city of the P10 takeoff shot (harbor / isles / delta / bay). */
    val scene: String = "harbor",
)

/** A flight in the air. Time is wall-clock based so it survives process death (persisted). */
data class ActiveFlight(
    val booking: Booking,
    val startedAt: Long,
    val pausedAccumMs: Long = 0,
    val pausedAt: Long? = null,
    /** Clock multiplier: 1 for real flights; the demo autopilot (screen recording) flies faster. */
    val speed: Float = 1f,
) {
    val totalMs: Long get() = booking.minutes * 60_000L
    fun elapsedMs(now: Long = System.currentTimeMillis()): Long =
        ((now - startedAt - pausedAccumMs - (pausedAt?.let { now - it } ?: 0L)) * speed).toLong().coerceIn(0L, totalMs)
    fun progress(now: Long = System.currentTimeMillis()): Float = (elapsedMs(now).toFloat() / totalMs).coerceIn(0f, 1f)
    fun remainingMs(now: Long = System.currentTimeMillis()): Long = totalMs - elapsedMs(now)
    /** Wall-clock time left (what a notification chronometer should count down). */
    fun remainingWallMs(now: Long = System.currentTimeMillis()): Long = (remainingMs(now) / speed).toLong()
    val paused: Boolean get() = pausedAt != null
    fun isDone(now: Long = System.currentTimeMillis()) = elapsedMs(now) >= totalMs
}

/**
 * Process-wide flight session shared by the UI and the foreground [timer service]. Persisted to
 * SharedPreferences on every change so a killed process resumes mid-flight.
 */
object FlightSession {
    private val _active = MutableStateFlow<ActiveFlight?>(null)
    val active: StateFlow<ActiveFlight?> = _active
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        _active.value = load()
    }

    fun start(b: Booking, now: Long = System.currentTimeMillis(), speed: Float = 1f) = set(ActiveFlight(b, now, speed = speed))
    fun pause(now: Long = System.currentTimeMillis()) { _active.value?.takeIf { !it.paused }?.let { set(it.copy(pausedAt = now)) } }
    fun resume(now: Long = System.currentTimeMillis()) {
        _active.value?.let { a -> a.pausedAt?.let { p -> set(a.copy(pausedAt = null, pausedAccumMs = a.pausedAccumMs + (now - p))) } }
    }
    fun clear() = set(null)

    private fun set(a: ActiveFlight?) { _active.value = a; save(a) }

    private fun prefs() = appContext?.getSharedPreferences("ff_session", Context.MODE_PRIVATE)

    private fun save(a: ActiveFlight?) {
        val p = prefs() ?: return
        if (a == null) { p.edit().remove("active").apply(); return }
        val b = a.booking
        val o = JSONObject()
            .put("from", ap(b.from)).put("to", ap(b.to)).put("minutes", b.minutes).put("km", b.distanceKm)
            .put("seat", b.seat).put("cabin", b.cabin.name).put("scenario", b.scenario ?: "").put("scene", b.scene).put("created", b.createdAt)
            .put("startedAt", a.startedAt).put("pausedAccum", a.pausedAccumMs).put("pausedAt", a.pausedAt ?: -1L).put("speed", a.speed.toDouble())
        p.edit().putString("active", o.toString()).apply()
    }

    private fun load(): ActiveFlight? = runCatching {
        val s = prefs()?.getString("active", null) ?: return null
        val o = JSONObject(s)
        val b = Booking(
            apOf(o.getJSONObject("from")), apOf(o.getJSONObject("to")), o.getInt("minutes"), o.getInt("km"),
            o.getString("seat"), runCatching { Cabin.valueOf(o.getString("cabin")) }.getOrDefault(Cabin.Economy),
            o.getString("scenario").ifBlank { null },
            o.optLong("created", System.currentTimeMillis()), o.optString("scene", "harbor"),
        )
        val pa = o.getLong("pausedAt")
        ActiveFlight(b, o.getLong("startedAt"), o.getLong("pausedAccum"), if (pa < 0) null else pa, o.optDouble("speed", 1.0).toFloat())
    }.getOrNull()

    private fun ap(a: Airport) = JSONObject().put("i", a.iata).put("n", a.name).put("c", a.city).put("k", a.country).put("la", a.lat).put("lo", a.lon)
    private fun apOf(o: JSONObject) = Airport(o.getString("i"), o.getString("n"), o.getString("c"), o.getString("k"), o.getDouble("la"), o.getDouble("lo"))
}
