package com.focusflight.club

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.focusflight.club.ui.FocusFlightRoot
import com.focusflight.core.data.AppGraph
import com.focusflight.core.data.FlightSession
import com.focusflight.core.data.LocalAppGraph
import com.focusflight.core.designsystem.FocusFlightTheme

/**
 * Single activity. `adb shell am start -n com.focusflight.club/.MainActivity --ez demo true` starts the
 * demo autopilot (screen recordings): the app walks P1 → P11 → landing by itself.
 */
class MainActivity : ComponentActivity() {
    private var demo by mutableStateOf(false)
    private var shot by mutableStateOf<String?>(null)
    private var epoch by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        FlightSession.init(this)
        com.focusflight.core.data.I18n.init(this)
        com.focusflight.core.designsystem.FFAudio.init(this)
        // round 4: device tier (GPU / RAM / CPU / AGSL probe + a short frame-rate test)
        com.focusflight.core.designsystem.FFPerf.init(this)
        com.focusflight.core.designsystem.FFFonts.init(this)
        com.focusflight.core.designsystem.FFPerf.runFrameTest(this)
        com.focusflight.core.network.Membership.init(this)
        com.focusflight.feature.flight.map.TileJsonCache.warm(this)
        val graph = AppGraph.get(this)
        demo = intent?.getBooleanExtra("demo", false) == true
        shot = intent?.getStringExtra("shot")
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) com.focusflight.core.network.FeatureFlags.forceDailyLimit = intent?.getBooleanExtra("dailyLimit", false) == true
        intent?.getStringExtra("tier")?.let { t -> com.focusflight.core.designsystem.FFPerf.forced = runCatching { com.focusflight.core.designsystem.Tier.valueOf(t) }.getOrNull() }
        // debug / CI only: `--es lang zh|en` switches the app language before the first frame (font + copy screenshots)
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) intent?.getStringExtra("lang")?.let { l ->
            com.focusflight.core.data.I18n.set(this, if (l == "en") com.focusflight.core.data.AppLanguage.En else com.focusflight.core.data.AppLanguage.Zh)
        }
        setContent {
            CompositionLocalProvider(LocalAppGraph provides graph) {
                FocusFlightTheme {
                    key(epoch) {
                        val s = shot
                        if (s != null) com.focusflight.club.ui.DebugShot(s, onExit = { shot = null }) else FocusFlightRoot(demo = demo)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("demo", false)) { demo = true; epoch++ }
        com.focusflight.core.designsystem.FFPerf.forced = intent.getStringExtra("tier")?.let { t -> runCatching { com.focusflight.core.designsystem.Tier.valueOf(t) }.getOrNull() }
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) com.focusflight.core.network.FeatureFlags.forceDailyLimit = intent.getBooleanExtra("dailyLimit", false)
        intent.getStringExtra("shot")?.let { shot = it; epoch++ }
    }
}
