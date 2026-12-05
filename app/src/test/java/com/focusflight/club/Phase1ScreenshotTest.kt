package com.focusflight.club

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.focusflight.club.ui.FocusFlightApp
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FocusFlightTheme
import com.focusflight.core.designsystem.components.FlightNavBar
import com.focusflight.core.designsystem.components.FlightTab
import com.focusflight.core.designsystem.components.TakeoffButton
import com.focusflight.core.location.LocationRepository
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * JVM screenshots (Roborazzi + Robolectric native graphics) on the reference board's 375×667 pt canvas
 * at 4× density. Filament cannot run on the JVM, so the globe layer is an offline render produced by
 * tools/render_globe.py with the same textures, camera and light as GlobeRenderer.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w375dp-h667dp-xxxhdpi")
class Phase1ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val out = "build/outputs/roborazzi"

    private val globeImage: @Composable () -> Unit = {
        val bmp = BitmapFactory.decodeFile(File("src/test/assets/globe_p1.png").absolutePath).asImageBitmap()
        Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
    }

    private fun shoot(name: String, ms: Long, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { FocusFlightTheme { content() } }
        repeat((ms / 100).toInt()) { compose.mainClock.advanceTimeBy(100) }
        compose.onRoot().captureRoboImage("$out/$name.png")
    }

    @Test fun p1_focus() = shoot("p1_focus", 7000) {
        FocusFlightApp(place = LocationRepository.Fallback, globePreview = globeImage, greetingOverride = "Good evening!")
    }

    @Test fun p1_focus_morning() = shoot("p1_focus_morning", 7000) {
        FocusFlightApp(place = LocationRepository.Fallback, globePreview = globeImage, greetingOverride = "Good morning!")
    }

    @Test fun p2_stats_placeholder() = shoot("p2_stats_placeholder", 3000) {
        FocusFlightApp(place = LocationRepository.Fallback, initialTab = FlightTab.Stats, globePreview = globeImage, greetingOverride = "Good evening!")
    }

    @Test fun p3_archive_placeholder() = shoot("p3_archive_placeholder", 3000) {
        FocusFlightApp(place = LocationRepository.Fallback, initialTab = FlightTab.Archive, globePreview = globeImage, greetingOverride = "Good evening!")
    }

    @Test fun navbar_states() = shoot("navbar_states", 2000) {
        Box(Modifier.fillMaxSize().background(FFColors.Space)) {
            FlightNavBar(FlightTab.Focus, {}, Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 40.dp))
            TakeoffButton({}, Modifier.align(Alignment.TopEnd).padding(end = 24.dp, top = 40.dp))
            FlightNavBar(FlightTab.Stats, {}, Modifier.align(Alignment.Center))
            FlightNavBar(FlightTab.Archive, {}, Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp))
        }
    }
}
