package com.focusflight.feature.flight.map

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tan

/** Round 5: the day / night terminator (low-precision solar position, ~0.5° — plenty for a map shade). */
object Terminator {
    private fun rad(d: Double) = d * PI / 180.0
    private fun deg(r: Double) = r * 180.0 / PI

    /** Sub-solar point (lat, lon) at [ms]. */
    fun subSolar(ms: Long): Pair<Double, Double> {
        val d = ms / 86_400_000.0 - 10_957.5
        val g = rad((357.529 + 0.98560028 * d) % 360.0)
        val q = (280.459 + 0.98564736 * d) % 360.0
        val l = rad(q + 1.915 * sin(g) + 0.020 * sin(2 * g))
        val e = rad(23.439 - 0.00000036 * d)
        val decl = asin(sin(e) * sin(l))
        val ra = deg(atan2(cos(e) * sin(l), cos(l)))
        val gmst = (18.697374558 + 24.06570982441908 * d) % 24.0
        var lon = ra - gmst * 15.0
        lon = ((lon + 540.0) % 360.0) - 180.0
        return deg(decl) to lon
    }

    /** Closed ring (lat, lon) around the night hemisphere, clipped to the Web-Mercator latitude range. */
    fun nightRing(ms: Long): List<Pair<Double, Double>> {
        val (dec, lonS) = subSolar(ms)
        val dd = if (kotlin.math.abs(dec) < 0.1) 0.1 else dec
        val line = (-180..180 step 3).map { lon ->
            val lat = deg(atan(-cos(rad(lon - lonS)) / tan(rad(dd))))
            lat.coerceIn(-84.5, 84.5) to lon.toDouble()
        }
        val pole = if (dd > 0) -84.9 else 84.9
        return line + listOf(pole to 180.0, pole to -180.0)
    }
}

/**
 * Round 5: warms the tile caches ahead of the aircraft. Requests go through the same OkHttp client (and disk cache) that
 * MapLibre uses, so tiles the aircraft is about to fly over are local by the time the camera reaches them.
 */
object TilePrefetch {
    private val seen = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    private fun tile(lat: Double, lon: Double, z: Int): Pair<Int, Int> {
        val n = 1 shl z
        val x = floor((lon + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        val y = floor((1 - ln(tan(r) + 1 / cos(r)) / PI) / 2 * n).toInt().coerceIn(0, n - 1)
        return x to y
    }

    fun along(points: List<Pair<Double, Double>>, satellite: Boolean) {
        val client = MapLibreBoot.http ?: return
        val urls = LinkedHashSet<String>()
        for ((lat, lon) in points) {
            if (satellite) for (z in 11..12) {
                val (x, y) = tile(lat, lon, z)
                for (dx in -1..1) for (dy in -1..1) urls += MapStyles.SATELLITE.replace("{z}", "$z").replace("{x}", "${x + dx}").replace("{y}", "${y + dy}")
            }
            MapStyles.tileTemplate?.let { t ->
                val (x, y) = tile(lat, lon, 12)
                for (dx in -1..1) for (dy in -1..1) urls += t.replace("{z}", "12").replace("{x}", "${x + dx}").replace("{y}", "${y + dy}")
            }
        }
        for (u in urls) {
            if (!seen.add(u)) continue
            runCatching {
                client.newCall(okhttp3.Request.Builder().url(u).header("User-Agent", "FocusFlight").build()).enqueue(object : okhttp3.Callback {
                    override fun onFailure(call: okhttp3.Call, e: java.io.IOException) { seen.remove(u) }
                    override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) { response.use { it.body?.bytes() } }
                })
            }
        }
        if (seen.size > 4000) synchronized(seen) { val iter = seen.iterator(); repeat(2000) { if (iter.hasNext()) { iter.next(); iter.remove() } } }
    }
}
