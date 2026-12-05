package com.focusflight.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** A resolved "home" place shown on the Focus screen and used later as the departure airport origin. */
data class Place(val city: String, val lat: Double, val lon: Double, val source: Source) {
    enum class Source { Gps, Cached, Fallback }
}

/**
 * Current-city resolution: LocationManager (no Play Services dependency) → system Geocoder in English
 * (city names on the boards are English). Falls back to the last cached city, then to Ganzhou.
 */
class LocationRepository(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("ff_location", Context.MODE_PRIVATE)

    companion object {
        val Fallback = Place("Ganzhou", 25.8292, 114.9336, Place.Source.Fallback)
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun cached(): Place? {
        val city = prefs.getString("city", null) ?: return null
        return Place(city, prefs.getFloat("lat", 0f).toDouble(), prefs.getFloat("lon", 0f).toDouble(), Place.Source.Cached)
    }

    fun initial(): Place = cached() ?: Fallback

    suspend fun resolve(): Place {
        if (!hasPermission()) return initial()
        val loc = withTimeoutOrNull(8_000) { currentLocation() } ?: return initial()
        val city = withTimeoutOrNull(6_000) { geocode(loc.latitude, loc.longitude) }
            ?: cached()?.takeIf { distanceKm(it.lat, it.lon, loc.latitude, loc.longitude) < 40 }?.city
            ?: return Place(initial().city, loc.latitude, loc.longitude, Place.Source.Gps)
        prefs.edit().putString("city", city).putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
        return Place(city, loc.latitude, loc.longitude, Place.Source.Gps)
    }

    /**
     * Live city: low-power updates (network / passive providers, ≥ 5 min or ≥ 3 km apart). Each fix far
     * enough from the last one is reverse-geocoded and cached, so the Focus screen follows the user.
     */
    @SuppressLint("MissingPermission")
    fun updates(): kotlinx.coroutines.flow.Flow<Place> = kotlinx.coroutines.flow.callbackFlow {
        if (!hasPermission()) { close(); return@callbackFlow }
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var lastLat = Double.NaN; var lastLon = Double.NaN
        val listener = android.location.LocationListener { loc ->
            if (!lastLat.isNaN() && distanceKm(lastLat, lastLon, loc.latitude, loc.longitude) < 3.0) return@LocationListener
            lastLat = loc.latitude; lastLon = loc.longitude
            launch {
                val city = withTimeoutOrNull(6_000) { geocode(loc.latitude, loc.longitude) } ?: cached()?.city ?: Fallback.city
                prefs.edit().putString("city", city).putFloat("lat", loc.latitude.toFloat()).putFloat("lon", loc.longitude.toFloat()).apply()
                trySend(Place(city, loc.latitude, loc.longitude, Place.Source.Gps))
            }
        }
        val providers = lm.getProviders(true).filter { it == LocationManager.NETWORK_PROVIDER || it == LocationManager.PASSIVE_PROVIDER || it == LocationManager.GPS_PROVIDER }
        val use = providers.firstOrNull { it == LocationManager.NETWORK_PROVIDER } ?: providers.firstOrNull { it == LocationManager.PASSIVE_PROVIDER } ?: providers.firstOrNull()
        if (use != null) runCatching { lm.requestLocationUpdates(use, 5 * 60_000L, 3000f, listener, android.os.Looper.getMainLooper()) }
        awaitClose { runCatching { lm.removeUpdates(listener) } }
    }

    @SuppressLint("MissingPermission")
    private suspend fun currentLocation(): Location? {
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = lm.getProviders(true)
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 30 * 60_000) return last
        val provider = when {
            LocationManager.NETWORK_PROVIDER in providers -> LocationManager.NETWORK_PROVIDER
            LocationManager.GPS_PROVIDER in providers -> LocationManager.GPS_PROVIDER
            else -> return last
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val fresh = suspendCancellableCoroutine<Location?> { cont ->
                val signal = CancellationSignal()
                cont.invokeOnCancellation { signal.cancel() }
                lm.getCurrentLocation(provider, signal, app.mainExecutor) { cont.resume(it) }
            }
            return fresh ?: last
        }
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine<Location?> { cont ->
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, { cont.resume(it) }, android.os.Looper.getMainLooper())
            }
        } ?: last
    }

    private suspend fun geocode(lat: Double, lon: Double): String? {
        if (!Geocoder.isPresent()) return null
        val g = Geocoder(app, Locale.ENGLISH)
        val list: List<Address>? = if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                g.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) { if (cont.isActive) cont.resume(addresses) }
                    override fun onError(errorMessage: String?) { if (cont.isActive) cont.resume(null) }
                })
            }
        } else withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION") runCatching { g.getFromLocation(lat, lon, 1) }.getOrNull()
        }
        val a = list?.firstOrNull() ?: return null
        return (a.locality ?: a.subAdminArea ?: a.adminArea)?.removeSuffix(" City")?.removeSuffix(" Shi")
    }

    private fun distanceKm(a: Double, b: Double, c: Double, d: Double): Double {
        val out = FloatArray(1); Location.distanceBetween(a, b, c, d, out); return out[0] / 1000.0
    }
}
