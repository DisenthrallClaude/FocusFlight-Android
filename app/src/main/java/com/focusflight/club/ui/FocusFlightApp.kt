package com.focusflight.club.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFMotion
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.LocalDesignScale
import com.focusflight.core.designsystem.Starfield
import com.focusflight.core.designsystem.components.FlightNavBar
import com.focusflight.core.designsystem.components.FlightTab
import com.focusflight.core.designsystem.components.NavGeometry
import com.focusflight.core.designsystem.components.TakeoffButton
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du
import com.focusflight.core.designsystem.glass
import com.focusflight.core.designsystem.rememberHaptics
import com.focusflight.core.location.Place
import com.focusflight.feature.archive.ArchiveScreen
import com.focusflight.feature.focus.FocusHeader
import com.focusflight.feature.focus.globe.GlobeStage
import com.focusflight.feature.focus.globe.rememberGlobeState
import com.focusflight.feature.focus.rememberGreeting
import com.focusflight.feature.stats.StatsScreen
import kotlinx.coroutines.delay

/**
 * App shell. The globe is one persistent stage behind every tab (no re-creation of the Filament
 * engine when switching), the tab content cross-fades over it, and the nav capsule + takeoff control
 * are fixed chrome. P5–P11 (route → boarding → seat → takeoff → in-flight) will push full-screen
 * destinations on top of this shell; P8–P10 hide the chrome.
 *
 * @param globePreview substitute for the Filament view in JVM screenshot tests.
 * @param greetingOverride fixes the greeting for deterministic screenshots.
 */
@Composable
fun FocusFlightApp(
    place: Place,
    initialTab: FlightTab = FlightTab.Focus,
    globePreview: (@Composable () -> Unit)? = null,
    greetingOverride: String? = null,
    animateIntro: Boolean = true,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    val haptics = rememberHaptics()
    val globe = rememberGlobeState(place.lat, place.lon)
    LaunchedEffect(place.lat, place.lon) { globe.setHome(place.lat, place.lon) }
    if (globePreview != null) globe.swayEnabled = false
    val greeting = greetingOverride ?: rememberGreeting()
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { delay(2200); toast = null } }

    val onFocus = tab == FlightTab.Focus
    val centered by animateFloatAsState(if (onFocus) 0f else 1f, FFMotion.layout(), label = "center")
    val globeDim by animateFloatAsState(
        when (tab) { FlightTab.Focus -> 1f; FlightTab.Stats -> 0.62f; FlightTab.Archive -> 0f }, tween(700, easing = FFMotion.Gentle), label = "dim",
    )
    val globeLift by animateFloatAsState(if (tab == FlightTab.Stats) 1f else 0f, FFMotion.layout(), label = "lift")

    BoxWithConstraints(Modifier.fillMaxSize().background(FFColors.Space)) {
        val s = LocalDesignScale.current
        val wDu = maxWidth.value / s
        Starfield(Modifier.fillMaxSize())

        GlobeStage(
            state = globe,
            modifier = Modifier.graphicsLayer {
                alpha = globeDim
                translationY = -globeLift * size.height * 0.36f
                val k = 1f - 0.1f * globeLift
                scaleX = k; scaleY = k
            },
            interactive = onFocus,
            visible = globeDim > 0.01f,
            showPin = onFocus,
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
                FlightTab.Focus -> FocusHeader(greeting = greeting, city = place.city, animateIn = animateIntro)
                FlightTab.Stats -> StatsScreen()
                FlightTab.Archive -> ArchiveScreen()
            }
        }

        // ---- chrome ----
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottom: Dp = max(20.7.du, navInset + 8.dp)
        val leftFocus = 23.7f
        val leftCentered = (wDu - NavGeometry.WIDTH) / 2f
        val left = leftFocus + (leftCentered - leftFocus) * centered
        FlightNavBar(
            selected = tab,
            onSelect = { haptics.select(); tab = it },
            modifier = Modifier.align(Alignment.BottomStart).padding(bottom = bottom).offset(x = left.du),
        )
        TakeoffButton(
            onClick = { toast = "Route planning arrives in Phase 3" },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = bottom, end = (375f - 324f - 26.85f).du)
                .graphicsLayer {
                    val k = 1f - centered
                    alpha = k; scaleX = 0.6f + 0.4f * k; scaleY = 0.6f + 0.4f * k
                    translationX = centered * 40f * density
                },
        )

        AnimatedVisibility(
            visible = toast != null,
            enter = fadeIn(tween(250)) + slideInVertically(tween(450, easing = FFMotion.Cinematic)) { -it },
            exit = fadeOut(tween(250)) + slideOutVertically(tween(300)) { -it },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 52.dp),
        ) {
            Box(Modifier.glass(corner = 18.du).padding(horizontal = 16.du, vertical = 10.du)) {
                Text(toast ?: "", style = FFType.label(9.dsp), color = FFColors.Silver100)
            }
        }
    }
}
