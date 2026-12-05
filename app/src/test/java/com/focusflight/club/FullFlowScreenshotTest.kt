package com.focusflight.club

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.focusflight.club.ui.FocusFlightApp
import com.focusflight.core.data.AirportCatalog
import com.focusflight.core.data.AppGraph
import com.focusflight.core.data.Booking
import com.focusflight.core.data.FlightSession
import com.focusflight.core.data.Geo
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.data.SampleData
import com.focusflight.core.designsystem.AssetImages
import com.focusflight.core.designsystem.FocusFlightTheme
import com.focusflight.core.designsystem.components.FlightTab
import com.focusflight.core.location.LocationRepository
import com.focusflight.feature.archive.ArchiveScreen
import com.focusflight.feature.flight.BoardingScreen
import com.focusflight.feature.flight.CabinScreen
import com.focusflight.feature.flight.FlightJourneyScreen
import com.focusflight.feature.flight.RoutePlannerScreen
import com.focusflight.feature.flight.Take
import com.focusflight.feature.flight.map.MapPreview
import com.focusflight.feature.focus.three.FilamentSupport
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

/**
 * JVM screenshots of every board P1–P11 (Roborazzi + Robolectric native graphics) on the reference
 * canvas (375×667 pt for P1–P10, 414×896 pt for P11) at 4× density. Filament and MapLibre need a GPU,
 * so the globe is an offline render and maps draw their static stand-in; the emulator job captures the
 * real renderers.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h667dp-xxxhdpi")
class FullFlowScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val out = "build/outputs/roborazzi"
    private val catalog = AirportCatalog.builtIn()
    private val now = System.currentTimeMillis()
    private val graph by lazy { AppGraph.forTests(SampleData.flights(now, catalog), catalog = catalog) }
    private val booking by lazy {
        val o = catalog.get("KOW")!!; val d = catalog.get("HCZ")!!
        val km = Geo.distanceKm(o.lat, o.lon, d.lat, d.lon)
        Booking(o, d, 30, km.roundToInt(), seat = "19D", scenario = "阅读")
    }

    @Before fun setUp() {
        MapPreview.enabled = true
        FilamentSupport.disabledForTests = true
        AssetImages.synchronous = true
        FlightSession.clear()
    }

    private val globeImage: @Composable () -> Unit = {
        val bmp = BitmapFactory.decodeFile(File("src/test/assets/globe_p1.png").absolutePath).asImageBitmap()
        Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
    }

    private fun shoot(name: String, ms: Long, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { CompositionLocalProvider(LocalAppGraph provides graph) { FocusFlightTheme { content() } } }
        repeat((ms / 100).toInt()) { compose.mainClock.advanceTimeBy(100) }
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun p1_focus() = shoot("p1", 7000) {
        FocusFlightApp(place = LocationRepository.Fallback, globePreview = globeImage, greetingOverride = "Good evening!")
    }

    @Test fun p2_stats() = shoot("p2", 3000) {
        FocusFlightApp(place = LocationRepository.Fallback, initialTab = FlightTab.Stats, globePreview = globeImage, greetingOverride = "Good evening!")
    }

    @Test fun p3_archive() = shoot("p3", 3000) {
        FocusFlightApp(place = LocationRepository.Fallback, initialTab = FlightTab.Archive, globePreview = globeImage, greetingOverride = "Good evening!")
    }

    @Test fun p4_archive_lower() = shoot("p4", 3000) { ArchiveScreen(initialScroll = 2600) }

    @Test fun p5_route() = shoot("p5", 3000) { RoutePlannerScreen(origin = booking.from, onBack = {}, onStart = {}) }

    @Test fun p6_boarding() = shoot("p6", 3000) { BoardingScreen(booking, onBack = {}, onTorn = {}) }

    @Test fun p7_tear() = shoot("p7", 3000) { BoardingScreen(booking, onBack = {}, onTorn = {}, startCheckedIn = true, freezeTear = 0.55f) }

    @Test fun p8_cabin() = shoot("p8", 3000) { CabinScreen(booking, onBack = {}, onBoard = {}) }

    @Test fun p9_pass() { FlightSession.start(booking); shoot("p9", 2500) { FlightJourneyScreen(intro = true, onExit = {}, freezeAt = 2.8f) } }

    @Test fun p10_takeoff() { FlightSession.start(booking); shoot("p10", 2500) { FlightJourneyScreen(intro = true, onExit = {}, freezeAt = 8.2f) } }

    @Config(qualifiers = "w414dp-h896dp-xxhdpi")
    @Test fun p11_inflight() { FlightSession.start(booking); shoot("p11", 2500) { FlightJourneyScreen(intro = false, onExit = {}, freezeAt = Take.END, freezeProgress = 0.17f) } }
}
