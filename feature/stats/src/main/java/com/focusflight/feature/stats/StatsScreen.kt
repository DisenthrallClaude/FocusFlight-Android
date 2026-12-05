package com.focusflight.feature.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.components.GlassCard
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du

/** Phase-1 placeholder for P2 (Stats). Layout skeleton only; live data arrives with Room in Phase 2. */
@Composable
fun StatsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 12.du).padding(top = 64.du),
        verticalArrangement = Arrangement.spacedBy(8.du),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.du)) {
            GlassCard(Modifier.weight(1f).height(102.du)) {
                Column {
                    Text("Focus Time", style = FFType.label(9.5.dsp), color = FFColors.Steel200)
                    Spacer(Modifier.height(4.du))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("0", style = FFType.mono(17.dsp), color = FFColors.White)
                        Text(" min", style = FFType.mono(10.dsp), color = FFColors.Steel200)
                    }
                }
            }
            GlassCard(Modifier.weight(1f).height(102.du)) {
                Text("Scenarios", style = FFType.label(9.5.dsp), color = FFColors.Steel200)
                Text("No Data", style = FFType.label(9.dsp), color = FFColors.Steel300, modifier = Modifier.align(Alignment.Center))
            }
        }
        GlassCard(Modifier.fillMaxWidth().height(200.du)) {
            Column {
                Text("Flights", style = FFType.label(9.5.dsp), color = FFColors.Steel200)
                Text("0", style = FFType.mono(17.dsp), color = FFColors.White)
            }
            Text("Stats · Phase 2", style = FFType.label(8.dsp), color = FFColors.Steel400, modifier = Modifier.align(Alignment.Center))
        }
        Box(Modifier.fillMaxWidth())
    }
}
