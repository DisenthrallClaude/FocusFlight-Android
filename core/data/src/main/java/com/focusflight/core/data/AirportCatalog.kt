package com.focusflight.core.data

import android.content.Context
import kotlin.math.abs
import kotlin.math.cos

/**
 * Bundled OurAirports subset (public domain): every large/medium airport with an IATA code plus
 * small airports with scheduled service — ~5.3k rows, `IATA|name|city|country|lat|lon|size`.
 */
class AirportCatalog(val all: List<Airport>) {
    private val byIata = all.associateBy { it.iata }

    fun get(iata: String): Airport? = byIata[iata.uppercase()]

    /** Airport nearest to a point (the departure airport for the user's location). */
    fun nearest(lat: Double, lon: Double): Airport =
        all.minByOrNull { Geo.distanceKm(lat, lon, it.lat, it.lon) } ?: FALLBACK.first()

    /** Airports within [maxKm] of the origin, with distance, nearest first. */
    fun within(origin: Airport, maxKm: Double, minKm: Double = 40.0): List<Pair<Airport, Double>> {
        val dLat = maxKm / 111.0
        val dLon = maxKm / (111.0 * cos(Math.toRadians(origin.lat)).coerceAtLeast(0.05))
        return all.asSequence()
            .filter { it.iata != origin.iata && abs(it.lat - origin.lat) <= dLat && abs(wrap(it.lon - origin.lon)) <= dLon }
            .map { it to Geo.distanceKm(origin.lat, origin.lon, it.lat, it.lon) }
            .filter { it.second in minKm..maxKm }
            .sortedBy { it.second }
            .toList()
    }

    /** Destinations ranked by how close their flight time is to [minutes]. */
    fun forDuration(origin: Airport, minutes: Int, count: Int = 12): List<Pair<Airport, Double>> {
        val target = Geo.kmFor(minutes)
        val pool = within(origin, maxOf(target * 1.9, 250.0))
        val ranked = pool.sortedWith(compareBy({ abs(it.second - target) }, { -sizeRank(it.first) }))
        return ranked.take(count)
    }

    fun search(q: String, limit: Int = 40): List<Airport> {
        val s = q.trim()
        if (s.isEmpty()) return emptyList()
        val up = s.uppercase()
        return all.asSequence().map { a ->
            val score = when {
                a.iata == up -> 0
                a.city.equals(s, true) -> 1
                a.city.startsWith(s, true) -> 2
                a.name.startsWith(s, true) -> 3
                a.city.contains(s, true) || a.name.contains(s, true) -> 4
                else -> 99
            }
            a to score
        }.filter { it.second < 99 }.sortedWith(compareBy({ it.second }, { -sizeRank(it.first) })).map { it.first }.take(limit).toList()
    }

    private fun sizeRank(a: Airport) = when (a.size) { 'L' -> 2; 'M' -> 1; else -> 0 }
    private fun wrap(d: Double): Double = ((d + 540) % 360) - 180

    companion object {
        @Volatile private var cached: AirportCatalog? = null

        fun fromAssets(context: Context): AirportCatalog = cached ?: synchronized(this) {
            cached ?: runCatching {
                context.assets.open("airports.psv").bufferedReader(Charsets.UTF_8).useLines { lines ->
                    AirportCatalog(lines.mapNotNull { parse(it) }.toList())
                }
            }.getOrElse { builtIn() }.also { cached = it }
        }

        private fun parse(line: String): Airport? {
            val p = line.split('|')
            if (p.size < 7) return null
            return Airport(p[0], p[1], p[2], p[3], p[4].toDoubleOrNull() ?: return null, p[5].toDoubleOrNull() ?: return null, p[6].firstOrNull() ?: 'M')
        }

        val FALLBACK = listOf(
            Airport("KOW", "Ganzhou Huangjin Airport", "Ganzhou", "CN", 25.8533, 114.7789, 'S'),
            Airport("HCZ", "Chenzhou Beihu Airport", "Chenzhou", "CN", 25.7534, 112.8454),
            Airport("LCX", "Liancheng Guanzhishan Airport", "Longyan", "CN", 25.6759, 116.7459),
            Airport("MXZ", "Meizhou Meixian Changgangji International Airport", "Meizhou", "CN", 24.2634, 116.0979, 'S'),
            Airport("YIC", "Yichun Mingyueshan Airport", "Yichun", "CN", 27.8025, 114.3062),
            Airport("HNY", "Hengyang Nanyue Airport", "Hengyang", "CN", 26.7221, 112.618),
            Airport("LLF", "Yongzhou Lingling Airport", "Yongzhou", "CN", 26.3387, 111.61),
            Airport("JGS", "Jinggangshan Airport", "Ji'an", "CN", 26.8569, 114.737),
            Airport("KHN", "Nanchang Changbei International Airport", "Nanchang", "CN", 28.865, 115.9),
            Airport("CAN", "Guangzhou Baiyun International Airport", "Guangzhou", "CN", 23.3924, 113.299, 'L'),
            Airport("SZX", "Shenzhen Bao'an International Airport", "Shenzhen", "CN", 22.6393, 113.811, 'L'),
            Airport("CSX", "Changsha Huanghua International Airport", "Changsha", "CN", 28.1892, 113.22, 'L'),
            Airport("XMN", "Xiamen Gaoqi International Airport", "Xiamen", "CN", 24.544, 118.128, 'L'),
            Airport("PEK", "Beijing Capital International Airport", "Beijing", "CN", 40.0801, 116.585, 'L'),
            Airport("PVG", "Shanghai Pudong International Airport", "Shanghai", "CN", 31.1434, 121.805, 'L'),
            Airport("HKG", "Hong Kong International Airport", "Hong Kong", "HK", 22.308, 113.918, 'L'),
        )

        fun builtIn() = AirportCatalog(FALLBACK)
    }
}
