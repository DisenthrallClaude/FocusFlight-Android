package com.focusflight.feature.flight.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.focusflight.core.data.AirplaneMode
import com.focusflight.core.data.FlightSession
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Foreground "in flight" service: keeps the focus timer honest while the app is in the background,
 * shows an ongoing notification with a live countdown chronometer + remaining distance and
 * Pause/Resume/End actions, applies Do Not Disturb during the flight when the Airplane Mode
 * preference is on, and posts a "landed" notification when time is up.
 */
class FocusFlightService : Service() {
    companion object {
        const val CHANNEL = "ff_flight"
        const val CHANNEL_DONE = "ff_landed"
        const val ID = 4201
        const val ACTION_PAUSE = "ff.pause"
        const val ACTION_RESUME = "ff.resume"
        const val ACTION_END = "ff.end"
        const val EXTRA_DND = "dnd"
        /** Set by the UI so an End tapped in the notification can be recorded as canceled. */
        @Volatile var onEndRequested: (() -> Unit)? = null

        fun start(context: Context, airplane: AirplaneMode) {
            val i = Intent(context, FocusFlightService::class.java).putExtra(EXTRA_DND, airplane == AirplaneMode.On)
            runCatching { ContextCompat.startForegroundService(context, i) }
        }

        fun stop(context: Context) { runCatching { context.stopService(Intent(context, FocusFlightService::class.java)) } }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var dndApplied = false
    private var previousFilter = NotificationManager.INTERRUPTION_FILTER_ALL
    private val tick = object : Runnable {
        override fun run() {
            val a = FlightSession.active.value
            if (a == null) { stopSelf(); return }
            if (a.isDone()) { landed(); return }
            notifyProgress()
            handler.postDelayed(this, if (a.speed > 1f) 2_000 else 15_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        FlightSession.init(this)
        channels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> FlightSession.pause()
            ACTION_RESUME -> FlightSession.resume()
            ACTION_END -> {
                onEndRequested?.invoke() ?: com.focusflight.core.data.FlightRecorder.finish(this, com.focusflight.core.data.FlightStatus.CANCELED)
                restoreDnd(); ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf(); return START_NOT_STICKY
            }
        }
        val n = build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        runCatching { ServiceCompat.startForeground(this, ID, n, type) }
        if (intent?.getBooleanExtra(EXTRA_DND, false) == true) applyDnd()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        restoreDnd()
        super.onDestroy()
    }

    private fun nm() = getSystemService(NotificationManager::class.java)

    private fun channels() {
        if (Build.VERSION.SDK_INT >= 26) {
            nm().createNotificationChannel(NotificationChannel(CHANNEL, "In flight", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            nm().createNotificationChannel(NotificationChannel(CHANNEL_DONE, "Landed", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun contentIntent(): PendingIntent {
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            ?: Intent()
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(a: String, code: Int) = PendingIntent.getService(this, code, Intent(this, FocusFlightService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun build(): android.app.Notification {
        val a = FlightSession.active.value
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(com.focusflight.feature.flight.R.drawable.ic_stat_plane)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(contentIntent())
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (a == null) return b.setContentTitle("FocusFlight").build()
        val bk = a.booking
        val remainMs = a.remainingWallMs()
        val remainKm = (bk.distanceKm * (1f - a.progress())).toInt()
        b.setContentTitle("${bk.from.iata} → ${bk.to.iata} · ${bk.to.city}")
            .setContentText(if (a.paused) "Paused · ${a.remainingMs() / 60_000} min left" else "$remainKm km to go${bk.scenario?.let { " · $it" } ?: ""}")
            .setProgress(1000, (a.progress() * 1000).toInt(), false)
        if (!a.paused) {
            b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(System.currentTimeMillis() + remainMs).setShowWhen(true)
            b.addAction(0, "Pause", action(ACTION_PAUSE, 1))
        } else {
            b.addAction(0, "Resume", action(ACTION_RESUME, 2))
        }
        b.addAction(0, "End flight", action(ACTION_END, 3))
        return b.build()
    }

    private fun notifyProgress() = runCatching { nm().notify(ID, build()) }

    private fun landed() {
        val a = FlightSession.active.value
        val n = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(com.focusflight.feature.flight.R.drawable.ic_stat_plane)
            .setContentTitle(a?.let { "Landed in ${it.booking.to.city}" } ?: "Landed")
            .setContentText(a?.let { "${it.booking.minutes} minutes of focus · ${it.booking.distanceKm} km" } ?: "")
            .setContentIntent(contentIntent()).setAutoCancel(true).build()
        runCatching { nm().notify(ID + 1, n) }
        restoreDnd()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun applyDnd() {
        val nm = nm()
        if (!nm.isNotificationPolicyAccessGranted || dndApplied) return
        previousFilter = nm.currentInterruptionFilter
        runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY); dndApplied = true }
    }

    private fun restoreDnd() {
        if (!dndApplied) return
        runCatching { nm().setInterruptionFilter(previousFilter) }
        dndApplied = false
    }
}

/** Do Not Disturb helpers for the in-flight Airplane button. */
object Dnd {
    fun granted(context: Context) = runCatching { context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted }.getOrDefault(false)
    fun isOn(context: Context) = runCatching { context.getSystemService(NotificationManager::class.java).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL }.getOrDefault(false)
    fun set(context: Context, on: Boolean): Boolean {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return false
        }
        return runCatching { nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL); true }.getOrDefault(false)
    }
}

/** Current conditions from Open-Meteo (free, no key). */
data class Weather(val tempC: Double, val code: Int, val windKmh: Double) {
    val label: String get() = when (code) {
        0 -> "Clear"; 1, 2 -> "Partly cloudy"; 3 -> "Overcast"; 45, 48 -> "Fog"
        in 51..57 -> "Drizzle"; in 61..67 -> "Rain"; in 71..77 -> "Snow"; in 80..82 -> "Showers"; in 95..99 -> "Thunderstorm"
        else -> "—"
    }
}

object WeatherClient {
    private val cache = HashMap<String, Pair<Long, Weather>>()

    /** Blocking; call from an IO dispatcher. Cached for 10 minutes per ~10 km cell. */
    fun current(lat: Double, lon: Double): Weather? {
        val key = "%.1f,%.1f".format(lat, lon)
        cache[key]?.let { if (SystemClock.elapsedRealtime() - it.first < 600_000) return it.second }
        return runCatching {
            val u = URL("https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,wind_speed_10m".format(java.util.Locale.US, lat, lon))
            val c = (u.openConnection() as HttpURLConnection).apply { connectTimeout = 6000; readTimeout = 6000 }
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val cur = JSONObject(body).getJSONObject("current")
            Weather(cur.getDouble("temperature_2m"), cur.getInt("weather_code"), cur.getDouble("wind_speed_10m"))
        }.getOrNull()?.also { cache[key] = SystemClock.elapsedRealtime() to it }
    }
}
