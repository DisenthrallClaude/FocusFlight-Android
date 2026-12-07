package com.focusflight.core.data

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.focusflight.core.data.db.AirportVisitEntity
import com.focusflight.core.data.db.FlightEntity
import com.focusflight.core.data.db.FocusFlightDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.datastore.preferences.core.Preferences as DsPrefs

interface FlightRepository {
    fun flights(): Flow<List<Flight>>
    fun flight(id: Long): Flow<Flight?>
    fun visits(): Flow<List<AirportVisit>>
    suspend fun record(flight: Flight): Long
    suspend fun update(flight: Flight)
    suspend fun delete(id: Long)
    suspend fun clearSamples()
    suspend fun clearAll()
}

interface PrefsRepository {
    val prefs: Flow<Preferences>
    suspend fun update(transform: (Preferences) -> Preferences)
}

// ---------------------------------------------------------------- Room

private fun FlightEntity.toModel() = Flight(
    id = id,
    from = Airport(fromIata, fromName, fromCity, "", fromLat, fromLon),
    to = Airport(toIata, toName, toCity, "", toLat, toLon),
    seat = seat, cabin = cabin, plannedMinutes = plannedMinutes, focusedSeconds = focusedSeconds,
    distanceKm = distanceKm, startedAt = startedAt, endedAt = endedAt,
    status = runCatching { FlightStatus.valueOf(status) }.getOrDefault(FlightStatus.CANCELED), scenario = scenario,
)

private fun Flight.toEntity(sample: Boolean = false) = FlightEntity(
    id = id, fromIata = from.iata, fromCity = from.city, fromName = from.name, fromLat = from.lat, fromLon = from.lon,
    toIata = to.iata, toCity = to.city, toName = to.name, toLat = to.lat, toLon = to.lon, seat = seat, cabin = cabin,
    plannedMinutes = plannedMinutes, focusedSeconds = focusedSeconds, distanceKm = distanceKm, startedAt = startedAt,
    endedAt = endedAt, status = status.name, scenario = scenario, sample = sample,
)

private fun AirportVisitEntity.toModel() = AirportVisit(iata, city, name, lat, lon, visits, firstVisit, lastVisit)

class RoomFlightRepository(private val db: FocusFlightDb) : FlightRepository {
    private val dao = db.flights()
    override fun flights() = dao.all().map { l -> l.map { it.toModel() } }
    override fun flight(id: Long) = dao.byId(id).map { it?.toModel() }
    override fun visits() = dao.visits().map { l -> l.map { it.toModel() } }
    override suspend fun record(flight: Flight): Long { val id = dao.insert(flight.toEntity()); dao.rebuildVisits(); return id }
    suspend fun recordSample(flight: Flight) { dao.insert(flight.toEntity(sample = true)) }
    override suspend fun update(flight: Flight) { dao.update(flight.toEntity()); dao.rebuildVisits() }
    override suspend fun delete(id: Long) { dao.delete(id); dao.rebuildVisits() }
    override suspend fun clearSamples() { dao.deleteSamples(); dao.rebuildVisits() }
    override suspend fun clearAll() { dao.deleteAll(); dao.rebuildVisits() }
    suspend fun count() = dao.count()
    suspend fun rebuild() = dao.rebuildVisits()
}

// ---------------------------------------------------------------- DataStore

class DataStorePrefsRepository(private val store: DataStore<DsPrefs>) : PrefsRepository {
    private object K {
        val airplane = stringPreferencesKey("airplane_mode")
        val icon = stringPreferencesKey("app_icon")
        val map = stringPreferencesKey("home_map_style")
        val scenarios = stringPreferencesKey("scenarios")
        val haptics = booleanPreferencesKey("haptics")
        val unit = stringPreferencesKey("unit")
        val screenOn = booleanPreferencesKey("keep_screen_on")
        val sounds = booleanPreferencesKey("sounds")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val ambience = booleanPreferencesKey("ambience")
        val homeWeather = booleanPreferencesKey("home_weather")
        val flightLook = stringPreferencesKey("flight_map_look")
        val porthole = stringPreferencesKey("porthole_view")
        val city = stringPreferencesKey("takeoff_city")
        val lastScene = stringPreferencesKey("last_scene")
        val volume = androidx.datastore.preferences.core.floatPreferencesKey("volume")
        val font = stringPreferencesKey("font_v4") // round 4: new key so upgraders get the Lishu default once
        val whiteNoise = stringPreferencesKey("white_noise")
        val quality = stringPreferencesKey("quality")
        val autoUpdate = booleanPreferencesKey("auto_update")
    }

    override val prefs: Flow<Preferences> = store.data.map { p -> read(p) }

    private fun read(p: DsPrefs): Preferences =
        Preferences(
            airplaneMode = p[K.airplane]?.let { runCatching { AirplaneMode.valueOf(it) }.getOrNull() } ?: AirplaneMode.NotSet,
            appIcon = p[K.icon]?.let { runCatching { AppIcon.valueOf(it) }.getOrNull() } ?: AppIcon.Default,
            homeMapStyle = p[K.map]?.let { runCatching { HomeMapStyle.valueOf(it) }.getOrNull() } ?: HomeMapStyle.Terra,
            scenarios = p[K.scenarios]?.split('\u001F')?.filter { it.isNotBlank() } ?: Preferences.DEFAULT_SCENARIOS,
            settings = Settings(
                haptics = p[K.haptics] ?: true,
                unit = p[K.unit]?.let { runCatching { DistanceUnit.valueOf(it) }.getOrNull() } ?: DistanceUnit.Km,
                keepScreenOn = p[K.screenOn] ?: true,
                sounds = p[K.sounds] ?: true,
                reduceMotion = p[K.reduceMotion] ?: false,
                ambience = p[K.ambience] ?: false,
                homeWeather = p[K.homeWeather] ?: true,
                volume = p[K.volume] ?: 0.8f,
                font = p[K.font]?.let { runCatching { FontChoice.valueOf(it) }.getOrNull() } ?: FontChoice.Lishu,
                whiteNoise = p[K.whiteNoise]?.let { runCatching { WhiteNoise.valueOf(it) }.getOrNull() } ?: WhiteNoise.Cabin,
                quality = p[K.quality]?.let { runCatching { QualityChoice.valueOf(it) }.getOrNull() } ?: QualityChoice.Auto,
                autoUpdate = p[K.autoUpdate] ?: true,
            ),
            flightMapLook = p[K.flightLook] ?: "Graphite",
            portholeView = p[K.porthole]?.let { runCatching { PortholeView.valueOf(it) }.getOrNull() } ?: PortholeView.Clouds,
            takeoffCity = p[K.city]?.let { runCatching { TakeoffCity.valueOf(it) }.getOrNull() } ?: TakeoffCity.Random,
            lastScene = p[K.lastScene],
        )

    override suspend fun update(transform: (Preferences) -> Preferences) {
        store.edit { p ->
            val cur = read(p)
            val n = transform(cur)
            p[K.airplane] = n.airplaneMode.name
            p[K.icon] = n.appIcon.name
            p[K.map] = n.homeMapStyle.name
            p[K.scenarios] = n.scenarios.joinToString("\u001F")
            p[K.haptics] = n.settings.haptics
            p[K.unit] = n.settings.unit.name
            p[K.screenOn] = n.settings.keepScreenOn
            p[K.sounds] = n.settings.sounds
            p[K.reduceMotion] = n.settings.reduceMotion
            p[K.ambience] = n.settings.ambience
            p[K.homeWeather] = n.settings.homeWeather
            p[K.volume] = n.settings.volume
            p[K.font] = n.settings.font.name
            p[K.whiteNoise] = n.settings.whiteNoise.name
            p[K.quality] = n.settings.quality.name
            p[K.autoUpdate] = n.settings.autoUpdate
            p[K.flightLook] = n.flightMapLook
            p[K.porthole] = n.portholeView.name
            p[K.city] = n.takeoffCity.name
            if (n.lastScene != null) p[K.lastScene] = n.lastScene else p.remove(K.lastScene)
        }
    }
}

// ---------------------------------------------------------------- In-memory (tests / previews)

class InMemoryFlightRepository(initial: List<Flight> = emptyList()) : FlightRepository {
    private val state = MutableStateFlow(initial.mapIndexed { i, f -> if (f.id == 0L) f.copy(id = i + 1L) else f })
    override fun flights(): Flow<List<Flight>> = state.map { l -> l.sortedByDescending { it.startedAt } }
    override fun flight(id: Long): Flow<Flight?> = state.map { l -> l.firstOrNull { it.id == id } }
    override fun visits(): Flow<List<AirportVisit>> = state.map { l -> visitsOf(l) }
    override suspend fun record(flight: Flight): Long {
        val id = (state.value.maxOfOrNull { it.id } ?: 0) + 1
        state.value = state.value + flight.copy(id = id); return id
    }
    override suspend fun update(flight: Flight) { state.value = state.value.map { if (it.id == flight.id) flight else it } }
    override suspend fun delete(id: Long) { state.value = state.value.filterNot { it.id == id } }
    override suspend fun clearSamples() { state.value = emptyList() }
    override suspend fun clearAll() { state.value = emptyList() }

    companion object {
        fun visitsOf(l: List<Flight>): List<AirportVisit> {
            val m = LinkedHashMap<String, AirportVisit>()
            for (f in l.filter { it.status == FlightStatus.COMPLETED }.sortedBy { it.startedAt }) {
                for (a in listOf(f.to)) {
                    val c = m[a.iata]
                    m[a.iata] = c?.copy(visits = c.visits + 1, lastVisit = f.endedAt)
                        ?: AirportVisit(a.iata, a.city, a.name, a.lat, a.lon, 1, f.endedAt, f.endedAt)
                }
            }
            return m.values.sortedByDescending { it.lastVisit }
        }
    }
}

class InMemoryPrefsRepository(initial: Preferences = Preferences()) : PrefsRepository {
    private val state = MutableStateFlow(initial)
    override val prefs: Flow<Preferences> = state
    override suspend fun update(transform: (Preferences) -> Preferences) { state.value = transform(state.value) }
}

// ---------------------------------------------------------------- graph

/** Hand-wired dependency graph (no DI framework needed at this size). */
class AppGraph(
    val flights: FlightRepository,
    val prefs: PrefsRepository,
    val airports: AirportCatalog,
) {
    companion object {
        @Volatile private var instance: AppGraph? = null

        fun get(context: Context): AppGraph = instance ?: synchronized(this) {
            instance ?: build(context.applicationContext).also { instance = it }
        }

        private fun build(app: Context): AppGraph {
            val db = FocusFlightDb.create(app)
            val repo = RoomFlightRepository(db)
            val store = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                produceFile = { app.preferencesDataStoreFile("focusflight") },
            )
            val catalog = AirportCatalog.fromAssets(app)
            val g = AppGraph(repo, DataStorePrefsRepository(store), catalog)
            CoroutineScope(Dispatchers.IO).launch { SampleData.seedIfFirstRun(app, repo, catalog) }
            return g
        }

        fun forTests(flights: List<Flight> = emptyList(), prefs: Preferences = Preferences(), catalog: AirportCatalog = AirportCatalog.builtIn()) =
            AppGraph(InMemoryFlightRepository(flights), InMemoryPrefsRepository(prefs), catalog)
    }
}

val LocalAppGraph = staticCompositionLocalOf<AppGraph> { error("AppGraph not provided") }

/** Distance unit from Settings, provided at the app root. */
val LocalDistanceUnit = androidx.compose.runtime.compositionLocalOf { DistanceUnit.Km }
