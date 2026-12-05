package com.focusflight.club.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
fun FocusFlightRoot(demo: Boolean = false) {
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
    FocusFlightApp(place = place, demo = demo, onApplyIcon = { AppIconSwitcher.apply(ctx, it) })
}
