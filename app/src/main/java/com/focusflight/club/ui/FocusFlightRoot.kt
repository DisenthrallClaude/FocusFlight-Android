package com.focusflight.club.ui

import android.Manifest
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
import com.focusflight.core.location.LocationRepository
import com.focusflight.core.location.Place

/** Wires platform concerns (permission, location) into the stateless [FocusFlightApp] shell. */
@Composable
fun FocusFlightRoot() {
    val ctx = LocalContext.current
    val repo = remember { LocationRepository(ctx) }
    var place by remember { mutableStateOf(repo.initial()) }
    var permissionEpoch by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionEpoch++
    }
    LaunchedEffect(Unit) {
        if (!repo.hasPermission()) {
            launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }
    LaunchedEffect(permissionEpoch) {
        val p: Place = repo.resolve()
        place = p
    }
    FocusFlightApp(place = place)
}
