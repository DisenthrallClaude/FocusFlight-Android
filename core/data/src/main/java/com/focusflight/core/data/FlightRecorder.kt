package com.focusflight.core.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Turns the active session into a Room record exactly once (landing → COMPLETED, End flight →
 * CANCELED) and clears the session. Shared by the in-flight screen and the notification's End action,
 * so Stats / Archive (Flows over Room) update wherever the flight ended.
 */
object FlightRecorder {
    private val lock = Mutex()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    @Volatile var lastRecordedId: Long = 0; private set

    fun finish(context: Context, status: FlightStatus, now: Long = System.currentTimeMillis(), onDone: (Long) -> Unit = {}) {
        val app = context.applicationContext
        FlightSession.init(app)
        val a = FlightSession.active.value ?: return
        FlightSession.clear()
        scope.launch {
            lock.withLock {
                val graph = AppGraph.get(app)
                val id = graph.flights.record(toFlight(a, status, now))
                lastRecordedId = id
                kotlinx.coroutines.withContext(Dispatchers.Main) { onDone(id) }
            }
        }
    }

    fun toFlight(a: ActiveFlight, status: FlightStatus, now: Long): Flight {
        val b = a.booking
        val focused = if (status == FlightStatus.COMPLETED) b.minutes * 60 else (a.elapsedMs(now) / 1000L).toInt()
        val dist = if (status == FlightStatus.COMPLETED) b.distanceKm else (b.distanceKm * a.progress(now)).toInt()
        return Flight(
            from = b.from, to = b.to, seat = b.seat, cabin = b.cabin.label, plannedMinutes = b.minutes,
            focusedSeconds = focused, distanceKm = dist, startedAt = a.startedAt, endedAt = now,
            status = status, scenario = b.scenario,
        )
    }
}
