package com.focusflight.core.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em

/** Inter (OFL) stands in for SF Pro; JetBrains Mono (OFL) for the tabular figures on boarding passes / timers. */
val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
    Font(R.font.inter_800, FontWeight.ExtraBold),
)

val JetMono = FontFamily(
    Font(R.font.jbmono_400, FontWeight.Normal),
    Font(R.font.jbmono_500, FontWeight.Medium),
    Font(R.font.jbmono_700, FontWeight.Bold),
)

object FFType {
    fun display(size: TextUnit) = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = size,
        letterSpacing = (-0.018).em, lineHeight = size * 1.12,
    )
    fun title(size: TextUnit) = TextStyle(
        fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = size,
        letterSpacing = (-0.012).em, lineHeight = size * 1.2,
    )
    fun label(size: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontFamily = Inter, fontWeight = weight, fontSize = size,
        letterSpacing = 0.005.em, lineHeight = size * 1.15,
    )
    fun mono(size: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontFamily = JetMono, fontWeight = weight, fontSize = size,
        letterSpacing = 0.em, lineHeight = size * 1.15,
    )
}
