package com.focusflight.core.data

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Airport from the bundled OurAirports subset (public domain). */
data class Airport(
    val iata: String,
    val name: String,
    val city: String,
    val country: String,
    val lat: Double,
    val lon: Double,
    val size: Char = 'M',
)

enum class FlightStatus { COMPLETED, CANCELED }

enum class Cabin(val en: String, val pitchDu: Float) {
    Economy("Economy", 0f), Premium("Premium Economy", 0f), Business("Business", 0f), First("First", 0f);
    val label: String get() = tx(en)
}

/** One focus session = one flight. */
data class Flight(
    val id: Long = 0,
    val from: Airport,
    val to: Airport,
    val seat: String,
    val cabin: String,
    val plannedMinutes: Int,
    val focusedSeconds: Int,
    val distanceKm: Int,
    val startedAt: Long,
    val endedAt: Long,
    val status: FlightStatus,
    val scenario: String?,
)

data class AirportVisit(
    val iata: String,
    val city: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val visits: Int,
    val firstVisit: Long,
    val lastVisit: Long,
)

enum class AirplaneMode(private val en: String) { NotSet("Not set"), On("On"), Off("Off");
    val label: String get() = tx(en) }

enum class AppIcon(private val en: String, val alias: String) {
    Default("Default", ".LauncherDefault"), Silver("Silver", ".LauncherSilver"), Midnight("Midnight", ".LauncherMidnight");
    val label: String get() = tx(en)
}

enum class HomeMapStyle(private val en: String, val brightness: Float, val contrast: Float) {
    Terra("Terra", 1f, 1f), Graphite("Graphite", 0.72f, 0.9f), Silver("Silver", 1.22f, 1.05f),
    /** round 3: true-colour Blue Marble and night-lights styles (AGSL globe; older devices show Terra). */
    Satellite("Satellite", 1f, 1f), City("City lights", 0.9f, 1f);
    val label: String get() = tx(en)
}

enum class DistanceUnit(private val en: String) { Km("Kilometers"), Mi("Miles");
    val label: String get() = tx(en) }

/** What the P11 cabin window shows when it opens. */
/** Round 4: only the sea of clouds is kept (rainbow and the procedural city were removed; old values migrate to Clouds). */
enum class PortholeView(private val en: String) { Clouds("Sea of clouds");
    val label: String get() = tx(en) }

/** Which stylised city the P10 takeoff shot climbs out of. */
enum class TakeoffCity(private val en: String, val key: String?) {
    Random("Random", null), Harbor("Harbor", "harbor"), Isles("Isles", "isles"), Delta("Delta", "delta"), Bay("Bay", "bay");
    val label: String get() = tx(en)
    companion object {
        // round 5: the 3D "isles" scene is out of the random rotation (still selectable explicitly)
        val scenes = listOf("harbor", "delta", "bay")
        fun pick(choice: TakeoffCity, last: String? = null, rnd: kotlin.random.Random = kotlin.random.Random.Default): String =
            choice.key ?: scenes.filter { it != last }.random(rnd)
    }
}

/** Typeface set (Settings → Font). All bundled faces are SIL OFL. */
enum class FontChoice(private val en: String, val sample: String) {
    Lishu("Lishu", "阿里妈妈刀隶体 · Inter"), Aviator("Aviator", "Space Grotesk · Inter"), Modern("Modern", "Sora · Manrope"), Classic("Classic", "Inter"),
    SourceHan("Source Han", "思源黑体 Noto Sans SC"), System("System", "Device font");
    val label: String get() = tx(en)
}

/** In-flight white noise (Settings → White noise): looping beds from assets/sfx. */
enum class WhiteNoise(private val en: String) { Off("Off"), Cabin("Cabin"), Rain("Rain"), Wind("Wind");
    val label: String get() = tx(en) }

/** Visual quality tier: Auto = the device check decides (Settings → Graphics quality). */
enum class QualityChoice(private val en: String) { Auto("Auto"), High("High"), Medium("Medium"), Low("Low");
    val label: String get() = tx(en) }

/** Distance in the user's unit ("322 km" / "200 mi"). */
fun formatDistance(km: Int, unit: DistanceUnit, spaced: Boolean = false): String {
    val sep = if (spaced) "  " else " "
    return if (unit == DistanceUnit.Km) "%,d${sep}km".format(km) else "%,d${sep}mi".format((km * 0.621371).toInt())
}
fun distanceValue(km: Int, unit: DistanceUnit): Int = if (unit == DistanceUnit.Km) km else (km * 0.621371).toInt()
fun DistanceUnit.short() = if (this == DistanceUnit.Km) "km" else "mi"

data class Settings(
    val haptics: Boolean = true,
    val unit: DistanceUnit = DistanceUnit.Km,
    val keepScreenOn: Boolean = true,
    val sounds: Boolean = true,
    val reduceMotion: Boolean = false,
    /** Synthesised cabin ambience (engine hum + air) while in flight. */
    val ambience: Boolean = false,
    /** Current weather line under the city on the Focus screen. */
    val homeWeather: Boolean = true,
    /** Master volume for sound effects and ambience, 0…1. */
    val volume: Float = 0.8f,
    val font: FontChoice = FontChoice.Lishu,
    /** Round 4: looping white noise while flying (default: cabin ambience). */
    val whiteNoise: WhiteNoise = WhiteNoise.Cabin,
    val quality: QualityChoice = QualityChoice.Auto,
    /** Check update.json on launch / daily. */
    val autoUpdate: Boolean = true,
)

data class Preferences(
    val airplaneMode: AirplaneMode = AirplaneMode.NotSet,
    val appIcon: AppIcon = AppIcon.Default,
    val homeMapStyle: HomeMapStyle = HomeMapStyle.Terra,
    val scenarios: List<String> = DEFAULT_SCENARIOS,
    val settings: Settings = Settings(),
    /** P11 map look, by MapLook name ("Graphite", "Silver", …). */
    val flightMapLook: String = "Graphite",
    val portholeView: PortholeView = PortholeView.Clouds,
    val takeoffCity: TakeoffCity = TakeoffCity.Random,
    /** Remember the Airplane Mode answer given in the per-flight prompt. */
    val lastScene: String? = null,
) {
    companion object {
        val DEFAULT_SCENARIOS = listOf("阅读", "锻炼", "工作", "学习", "冥想", "创作", "专注")
    }
}

object Geo {
    const val EARTH_KM = 6371.0
    /** Cruise speed used to turn distance into flight (focus) time: 322 km ≈ 30 min, as on the boards. */
    const val KM_PER_MIN = 10.733

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
        val dp = p2 - p1; val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * EARTH_KM * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    /** "45 min" / "2 h 05 min" (long-haul). */
    fun fmtDuration(min: Int, short: Boolean = false): String = when {
        min < 60 -> if (short) "${min}m" else "$min ${tx("min")}"
        short -> "%dh%02d".format(min / 60, min % 60)
        else -> if (min % 60 == 0) "${min / 60} ${tx("h")}" else "%d %s %02d %s".format(min / 60, tx("h"), min % 60, tx("min"))
    }

    fun minutesFor(km: Double): Int = (km / KM_PER_MIN).roundToInt().coerceAtLeast(1)
    fun kmFor(minutes: Int): Double = minutes * KM_PER_MIN

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2); val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /** Point at fraction [f] along the great circle. Returns (lat, lon). */
    fun interpolate(lat1: Double, lon1: Double, lat2: Double, lon2: Double, f: Double): Pair<Double, Double> {
        val p1 = Math.toRadians(lat1); val l1 = Math.toRadians(lon1)
        val p2 = Math.toRadians(lat2); val l2 = Math.toRadians(lon2)
        val d = distanceKm(lat1, lon1, lat2, lon2) / EARTH_KM
        if (d < 1e-9) return lat1 to lon1
        val a = sin((1 - f) * d) / sin(d); val b = sin(f * d) / sin(d)
        val x = a * cos(p1) * cos(l1) + b * cos(p2) * cos(l2)
        val y = a * cos(p1) * sin(l1) + b * cos(p2) * sin(l2)
        val z = a * sin(p1) + b * sin(p2)
        return Math.toDegrees(atan2(z, sqrt(x * x + y * y))) to Math.toDegrees(atan2(y, x))
    }

    /** Destination from a start point, bearing (deg) and distance (km). */
    fun destination(lat: Double, lon: Double, bearingDeg: Double, km: Double): Pair<Double, Double> {
        val d = km / EARTH_KM; val b = Math.toRadians(bearingDeg)
        val p1 = Math.toRadians(lat); val l1 = Math.toRadians(lon)
        val p2 = asin(sin(p1) * cos(d) + cos(p1) * sin(d) * cos(b))
        val l2 = l1 + atan2(sin(b) * sin(d) * cos(p1), cos(d) - sin(p1) * sin(p2))
        return Math.toDegrees(p2) to ((Math.toDegrees(l2) + 540) % 360 - 180)
    }
}
