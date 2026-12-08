package com.focusflight.club.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.launch
import com.focusflight.core.data.AirplaneMode
import com.focusflight.core.data.TakeoffCity
import com.focusflight.core.data.LocalDistanceUnit
import com.focusflight.core.designsystem.FFHaptics
import com.focusflight.core.designsystem.FFSound
import com.focusflight.core.designsystem.LocalReduceMotion
import com.focusflight.feature.focus.rememberHomeWeather
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.zIndex
import com.focusflight.core.data.AppIcon
import com.focusflight.core.data.Booking
import com.focusflight.core.data.FlightSession
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.data.Preferences
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.Starfield
import com.focusflight.core.designsystem.components.FlightNavBar
import com.focusflight.core.designsystem.components.FlightTab
import com.focusflight.core.designsystem.components.NavGeometry
import com.focusflight.core.designsystem.components.TakeoffButton
import com.focusflight.core.designsystem.components.Toast
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.rememberHaptics
import com.focusflight.core.location.Place
import com.focusflight.feature.archive.AirportsPage
import com.focusflight.feature.archive.ArchiveActions
import com.focusflight.feature.archive.ArchiveScreen
import com.focusflight.feature.archive.FlightDetailPage
import com.focusflight.feature.archive.PrefPage
import com.focusflight.feature.archive.PreferencePage
import com.focusflight.feature.archive.WorldCardPage
import com.focusflight.feature.flight.BoardingScreen
import com.focusflight.feature.flight.CabinScreen
import com.focusflight.feature.flight.FlightJourneyScreen
import com.focusflight.feature.flight.RoutePlannerScreen
import com.focusflight.feature.flight.service.FocusFlightService
import com.focusflight.feature.focus.FocusHeader
import com.focusflight.feature.focus.globe.GlobeStage
import com.focusflight.feature.focus.globe.rememberGlobeState
import com.focusflight.feature.focus.rememberGreeting
import com.focusflight.feature.stats.StatsScreen
import kotlinx.coroutines.delay

/** Destinations pushed over the tab shell. */
sealed interface Dest {
    data object Route : Dest
    data class Boarding(val booking: Booking) : Dest
    data class Seat(val booking: Booking) : Dest
    data class Journey(val intro: Boolean) : Dest
    data object Globe : Dest
    data class FlightDetail(val id: Long) : Dest
    data object Airports : Dest
    data object WorldCard : Dest
    data class Pref(val page: PrefPage) : Dest
    data object Membership : Dest
}

private val Dest.depth: Int get() = when (this) {
    Dest.Route -> 1; is Dest.Boarding -> 2; is Dest.Seat -> 3; is Dest.Journey -> 4
    else -> 1
}

/**
 * App shell. The globe is one persistent stage behind every tab (no re-creation of the Filament
 * engine when switching), tabs cross-fade over it, and the nav capsule + takeoff control are fixed
 * chrome. P5 → P11 (route → boarding → seat → takeoff → in-flight) and the Archive detail pages
 * push full-screen destinations on a back stack over this shell, which hides the chrome (P8–P10).
 *
 * @param globePreview substitute for the Filament view in JVM screenshot tests.
 * @param greetingOverride fixes the greeting for deterministic screenshots.
 * @param demo autopilot for screen recordings: walks the whole flow P1 → P11 → landing by itself.
 */
@Composable
fun FocusFlightApp(
    place: Place,
    initialTab: FlightTab = FlightTab.Focus,
    globePreview: (@Composable () -> Unit)? = null,
    greetingOverride: String? = null,
    animateIntro: Boolean = true,
    demo: Boolean = false,
    onApplyIcon: (AppIcon) -> Unit = {},
    initialStack: List<Dest> = emptyList(),
) {
    val ctx = LocalContext.current
    val graph = LocalAppGraph.current
    val prefs by graph.prefs.prefs.collectAsState(initial = Preferences())
    val active by FlightSession.active.collectAsState()
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    val stack = remember { mutableStateListOf<Dest>().apply { addAll(initialStack); if (isEmpty() && FlightSession.active.value != null && globePreview == null) add(Dest.Journey(intro = false)) } }
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    // Settings that act globally
    SideEffect {
        FFHaptics.enabled = prefs.settings.haptics
        FFSound.enabled = prefs.settings.sounds
        FFSound.ambienceEnabled = prefs.settings.ambience
        com.focusflight.core.designsystem.FFAudio.enabled = prefs.settings.sounds
        com.focusflight.core.designsystem.FFAudio.volume = prefs.settings.volume
        com.focusflight.core.designsystem.FFAudio.applyVolume()
        com.focusflight.core.designsystem.FFFonts.choice = prefs.settings.font
        com.focusflight.core.designsystem.FFPerf.override = when (prefs.settings.quality) {
            com.focusflight.core.data.QualityChoice.Auto -> null
            com.focusflight.core.data.QualityChoice.High -> com.focusflight.core.designsystem.Tier.High
            com.focusflight.core.data.QualityChoice.Medium -> com.focusflight.core.designsystem.Tier.Medium
            com.focusflight.core.data.QualityChoice.Low -> com.focusflight.core.designsystem.Tier.Low
        }
    }
    // in-app updates: on launch, then the Updater itself limits re-checks to once a day
    // round 5: check on every launch (Wi‑Fi → pre-download in the background) + a daily WorkManager check that notifies
    LaunchedEffect(prefs.settings.autoUpdate) {
        if (!demo && globePreview == null) {
            com.focusflight.core.network.Updater.schedule(ctx, prefs.settings.autoUpdate)
            if (prefs.settings.autoUpdate) com.focusflight.core.network.Updater.check(ctx)
        }
    }
    // home globe: the last flights as glowing arcs, major airports as city points
    val recent by graph.flights.flights().collectAsState(initial = emptyList())
    val homeRoutes = remember(recent) { recent.take(6).map { com.focusflight.feature.focus.globe.GlobeRoute(it.from.lat, it.from.lon, it.to.lat, it.to.lon, it.status == com.focusflight.core.data.FlightStatus.COMPLETED) } }
    val homeCities = remember(graph) { graph.airports.all.filter { it.size == 'L' }.take(400).map { it.lat to it.lon } }
    val globe = rememberGlobeState(place.lat, place.lon)
    LaunchedEffect(place.lat, place.lon) { globe.setHome(place.lat, place.lon) }
    if (globePreview != null) globe.swayEnabled = false
    val greeting = greetingOverride ?: rememberGreeting()
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { delay(2200); toast = null } }

    fun push(d: Dest) { stack.add(d) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun home() { stack.clear() }
    fun takeoff() {
        haptics.engage()
        if (FlightSession.active.value != null) push(Dest.Journey(intro = false)) else push(Dest.Route)
    }
    var askAirplane by remember { mutableStateOf<Booking?>(null) }
    var quotaPrompt by remember { mutableStateOf(false) }
    val member by com.focusflight.core.network.Membership.state.collectAsState()
    fun launch(b: Booking, dnd: Boolean) {
        val scene = TakeoffCity.pick(prefs.takeoffCity, prefs.lastScene)
        scope.launch { graph.prefs.update { it.copy(lastScene = scene) } }
        FlightSession.start(b.copy(scene = scene, createdAt = System.currentTimeMillis()), speed = if (demo) 30f else 1f)
        if (!demo && com.focusflight.core.network.FeatureFlags.DAILY_LIMIT) com.focusflight.core.network.Membership.consumeFlight()
        // the service is best effort: a refused foreground start (permission, background limits) must never block boarding
        runCatching { FocusFlightService.start(ctx, if (dnd) AirplaneMode.On else AirplaneMode.Off) }
        com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Boarding)
        stack.clear(); stack.add(Dest.Journey(intro = true))
    }
    fun board(b: Booking) {
        com.focusflight.core.network.Membership.rollMonth()
        if (!demo && com.focusflight.core.network.FeatureFlags.DAILY_LIMIT && !com.focusflight.core.network.Membership.canFlyNow()) { quotaPrompt = true; com.focusflight.core.designsystem.FFAudio.play(com.focusflight.core.designsystem.Sfx.Error); return }
        when (prefs.airplaneMode) {
            AirplaneMode.On -> launch(b, true)
            AirplaneMode.Off -> launch(b, false)
            AirplaneMode.NotSet -> if (demo) launch(b, false) else askAirplane = b
        }
    }

    // ---- demo autopilot: P1 → P2 → P3 → P1 → takeoff; every later screen drives itself ----
    LaunchedEffect(demo) {
        if (!demo) return@LaunchedEffect
        delay(5200); tab = FlightTab.Stats; haptics.select()
        delay(3200); tab = FlightTab.Archive; haptics.select()
        delay(3400); tab = FlightTab.Focus; haptics.select()
        delay(2600); if (stack.isEmpty()) takeoff()
    }

    BackHandler(enabled = stack.isNotEmpty()) { pop() }

    val top = stack.lastOrNull()
    val covered = top != null
    val onFocus = tab == FlightTab.Focus
    val centered by animateFloatAsState(if (onFocus) 0f else 1f, FFMotion.layout(), label = "center")
    val globeDim by animateFloatAsState(
        when (tab) { FlightTab.Focus -> 1f; FlightTab.Stats -> 0.62f; FlightTab.Archive -> 0f }, tween(700, easing = FFMotion.Gentle), label = "dim",
    )
    val globeLift by animateFloatAsState(if (tab == FlightTab.Stats) 1f else 0f, FFMotion.layout(), label = "lift")

    CompositionLocalProvider(LocalDistanceUnit provides prefs.settings.unit, LocalReduceMotion provides prefs.settings.reduceMotion) {
    BoxWithConstraints(Modifier.fillMaxSize().background(FFColors.Space)) {
        val s = LocalDesignScale.current
        val wDu = maxWidth.value / s
        // ------------------------------------------------ home (tabs) ----
        Box(Modifier.fillMaxSize()) {
            Starfield(Modifier.fillMaxSize())
            GlobeStage(
                state = globe,
                modifier = Modifier.graphicsLayer {
                    alpha = globeDim
                    translationY = -globeLift * size.height * 0.36f
                    val k = 1f - 0.1f * globeLift
                    scaleX = k; scaleY = k
                },
                interactive = onFocus && !covered,
                visible = globeDim > 0.01f && !covered,
                showPin = onFocus,
                brightness = prefs.homeMapStyle.brightness,
                style = prefs.homeMapStyle.ordinal,
                routes = homeRoutes,
                cities = homeCities,
                preview = globePreview,
            )
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    (fadeIn(tween(420, delayMillis = 90)) + scaleIn(tween(520, easing = FFMotion.Cinematic), initialScale = 0.965f)) togetherWith
                        (fadeOut(tween(220)) + scaleOut(tween(300), targetScale = 1.02f))
                },
                label = "tab",
            ) { t ->
                when (t) {
                    FlightTab.Focus -> FocusHeader(greeting = greeting, city = place.city, animateIn = animateIntro,
                        weather = if (prefs.settings.homeWeather && globePreview == null) rememberHomeWeather(place.lat, place.lon) else null)
                    FlightTab.Stats -> StatsScreen(
                        onOpenGlobe = { push(Dest.Globe) },
                        onOpenFlights = { tab = FlightTab.Archive },
                        onOpenFlight = { push(Dest.FlightDetail(it)) },
                    )
                    FlightTab.Archive -> ArchiveScreen(actions = ArchiveActions(
                        onOpenFlight = { push(Dest.FlightDetail(it)) },
                        onAirports = { push(Dest.Airports) },
                        onExplore3D = { push(Dest.Globe) },
                        onWorldCard = { push(Dest.WorldCard) },
                        onPref = { push(Dest.Pref(it)) },
                        onMembership = { push(Dest.Membership) },
                    ))
                }
            }

            // ---- chrome ----
            val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val bottom: Dp = max(34.du, navInset + 22.dp) // round-2: bar lifted
            val leftFocus = 23.7f
            val leftCentered = (wDu - NavGeometry.WIDTH) / 2f
            val left = leftFocus + (leftCentered - leftFocus) * centered
            FlightNavBar(
                selected = tab,
                onSelect = { haptics.select(); tab = it },
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = bottom).offset(x = left.du)
                    .graphicsLayer { // round-2: bigger capsule
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f * centered, 1f); scaleX = 1.16f; scaleY = 1.16f
                    },
            )
            TakeoffButton(
                onClick = { takeoff() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = bottom, end = (375f - 324f - 26.85f).du)
                    .graphicsLayer {
                        val k = 1f - centered
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)
                        alpha = k; scaleX = (0.6f + 0.4f * k) * 1.16f; scaleY = (0.6f + 0.4f * k) * 1.16f
                        translationX = centered * 40f * density
                    },
            )
            if (active != null && !covered) InFlightBanner(active!!, Modifier.align(Alignment.TopCenter)) { push(Dest.Journey(intro = false)) }
        }

        // ------------------------------------------------ pushed destinations ----
        val underlay by animateFloatAsState(if (covered) 1f else 0f, tween(if (covered) 140 else 520, delayMillis = if (covered) 0 else 120), label = "under")
        if (underlay > 0.001f) Box(Modifier.fillMaxSize().zIndex(9f).graphicsLayer { alpha = underlay }.background(FFColors.Space))
        AnimatedContent(
            targetState = top,
            transitionSpec = { destTransition(initialState, targetState) },
            modifier = Modifier.fillMaxSize().zIndex(10f),
            label = "dest",
        ) { d ->
            when (d) {
                null -> Box(Modifier.fillMaxSize())
                Dest.Route -> RoutePlannerScreen(
                    origin = remember(place.lat, place.lon) { graph.airports.nearest(place.lat, place.lon) },
                    onBack = { pop() }, onStart = { push(Dest.Boarding(it)) }, autopilot = demo,
                )
                is Dest.Boarding -> BoardingScreen(d.booking, onBack = { pop() }, onTorn = { pop(); push(Dest.Seat(d.booking)) }, autoTear = demo)
                is Dest.Seat -> CabinScreen(d.booking, onBack = { pop() }, onBoard = { board(it) }, autopilot = demo)
                is Dest.Journey -> FlightJourneyScreen(
                    intro = d.intro, demo = demo,
                    onExit = { home(); if (demo) tab = FlightTab.Archive },
                    onOpenFlight = { id -> home(); tab = FlightTab.Archive; push(Dest.FlightDetail(id)) },
                )
                Dest.Globe -> GlobeScreen(place, onBack = { pop() })
                is Dest.FlightDetail -> FlightDetailPage(d.id, onBack = { pop() })
                Dest.Airports -> AirportsPage(onBack = { pop() })
                Dest.Membership -> com.focusflight.feature.archive.MembershipPage(onBack = { pop() })
                Dest.WorldCard -> WorldCardPage(onBack = { pop() })
                is Dest.Pref -> PreferencePage(d.page, onBack = { pop() }, onApplyIcon = { onApplyIcon(it); toast = "App icon · ${it.label}" }, onMembership = { push(Dest.Membership) })
            }
        }
        askAirplane?.let { b ->
            Box(Modifier.fillMaxSize().zIndex(30f)) { AirplaneAskSheet(
                onChoice = { dnd, remember ->
                    askAirplane = null
                    if (remember) scope.launch { graph.prefs.update { it.copy(airplaneMode = if (dnd) AirplaneMode.On else AirplaneMode.Off) } }
                    launch(b, dnd)
                },
                onDismiss = { askAirplane = null },
            ) }
        }
        if (quotaPrompt) Box(Modifier.fillMaxSize().zIndex(31f)) {
            QuotaSheet(member, onDismiss = { quotaPrompt = false }, onMembership = { quotaPrompt = false; push(Dest.Membership) })
        }
        Box(Modifier.fillMaxSize().zIndex(32f)) { UpdateCard() }
        Box(Modifier.fillMaxSize().zIndex(40f)) { Toast(toast) }
    }
    }
}

private fun destTransition(from: Dest?, to: Dest?): ContentTransform {
    val cinematic = to is Dest.Journey || from is Dest.Journey
    if (cinematic) return fadeIn(tween(700, delayMillis = 120)) togetherWith fadeOut(tween(500))
    val forward = (to?.depth ?: 0) >= (from?.depth ?: 0) && to != null
    return if (forward) {
        (slideInHorizontally(tween(520, easing = FFMotion.Cinematic)) { it / 3 } + fadeIn(tween(360))) togetherWith
            (fadeOut(tween(260)) + scaleOut(tween(420), targetScale = 0.96f))
    } else {
        (fadeIn(tween(360)) + scaleIn(tween(420), initialScale = 0.96f)) togetherWith
            (slideOutHorizontally(tween(420, easing = FFMotion.Gentle)) { it / 3 } + fadeOut(tween(300)))
    }
}
