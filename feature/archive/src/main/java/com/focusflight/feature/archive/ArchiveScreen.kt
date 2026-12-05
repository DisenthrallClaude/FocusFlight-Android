package com.focusflight.feature.archive

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.font.FontWeight
import com.focusflight.core.designsystem.FFColors
import com.focusflight.core.designsystem.FFType
import com.focusflight.core.designsystem.components.GlassCard
import com.focusflight.core.designsystem.dsp
import com.focusflight.core.designsystem.du

/** Phase-1 placeholder for P3/P4 (Archive): section rhythm only. */
@Composable
fun ArchiveScreen(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 12.du).padding(top = 14.du),
        verticalArrangement = Arrangement.spacedBy(8.du),
    ) {
        GlassCard(Modifier.fillMaxWidth().height(78.du)) {
            Column {
                Text("— → —", style = FFType.display(17.dsp), color = FFColors.White)
                Spacer(Modifier.height(4.du))
                Text("Your first flight will land here", style = FFType.label(8.5.dsp), color = FFColors.Steel300)
            }
        }
        Spacer(Modifier.height(6.du))
        Text("WORLD", style = FFType.label(9.dsp, FontWeight.SemiBold), color = FFColors.Steel400)
        Row(horizontalArrangement = Arrangement.spacedBy(8.du)) {
            GlassCard(Modifier.weight(1f).height(92.du)) {
                Text("Your Globe\nExplore in 3D", style = FFType.label(8.5.dsp), color = FFColors.Silver100, modifier = Modifier.align(Alignment.BottomEnd))
            }
            GlassCard(Modifier.weight(1f).height(92.du)) {
                Text("World Card", style = FFType.label(9.5.dsp), color = FFColors.Silver100)
            }
        }
        GlassCard(Modifier.fillMaxWidth().height(96.du)) {
            Text("Airports", style = FFType.label(9.5.dsp), color = FFColors.Silver100)
            Text("Archive · Phase 2", style = FFType.label(8.dsp), color = FFColors.Steel400, modifier = Modifier.align(Alignment.Center))
        }
    }
}
