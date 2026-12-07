package com.focusflight.club.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.focusflight.core.location.LocationRepository
import com.focusflight.core.location.Place

/**
 * Wires platform concerns into the [FocusFlightApp] shell: location (P1 city + departure airport)
 * and notification permission (Android 13+, for the in-flight ongoing notification).
 */
@Composable
fun FocusFlightRoot(demo: Boolean = false, skipGate: Boolean = false) {
    val ctx = LocalContext.current
    val repo = remember { LocationRepository(ctx) }
    var place by remember { mutableStateOf(repo.initial()) }
    var permissionEpoch by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionEpoch++
    }
    LaunchedEffect(Unit) {
        val wanted = buildList {
            if (!repo.hasPermission()) { add(Manifest.permission.ACCESS_COARSE_LOCATION); add(Manifest.permission.ACCESS_FINE_LOCATION) }
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (wanted.isNotEmpty()) launcher.launch(wanted.toTypedArray())
    }
    LaunchedEffect(permissionEpoch) {
        val p: Place = repo.resolve()
        place = p
        // then follow the user: the city name / globe pin update when they move
        repo.updates().collect { place = it }
    }
    // round 4: the gate already uses the chosen font and quality tier (prefs load before the shell exists)
    val rootPrefs by com.focusflight.core.data.LocalAppGraph.current.prefs.prefs.collectAsState(initial = null)
    androidx.compose.runtime.SideEffect {
        rootPrefs?.settings?.let { st ->
            com.focusflight.core.designsystem.FFFonts.choice = st.font
            com.focusflight.core.designsystem.FFPerf.override = when (st.quality) {
                com.focusflight.core.data.QualityChoice.Auto -> null
                com.focusflight.core.data.QualityChoice.High -> com.focusflight.core.designsystem.Tier.High
                com.focusflight.core.data.QualityChoice.Medium -> com.focusflight.core.designsystem.Tier.Medium
                com.focusflight.core.data.QualityChoice.Low -> com.focusflight.core.designsystem.Tier.Low
            }
        }
    }
    // round 3: the liquid-glass moon gate opens every cold start (skipped when a flight is already in the air)
    var gate by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(!skipGate && com.focusflight.core.data.FlightSession.active.value == null) }
    val gateK = androidx.compose.animation.core.animateFloatAsState(if (gate) 1f else 0f, androidx.compose.animation.core.tween(700), label = "gate")
    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
        if (!gate || gateK.value < 1f) FocusFlightApp(place = place, demo = demo && !gate, onApplyIcon = { AppIconSwitcher.apply(ctx, it) })
        if (gateK.value > 0.001f) androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().graphicsLayer { alpha = gateK.value; val k = 1f + 0.06f * (1f - gateK.value); scaleX = k; scaleY = k }) {
            MoonGate(onEnter = { gate = false }, autopilot = demo)
        }
    }
}
