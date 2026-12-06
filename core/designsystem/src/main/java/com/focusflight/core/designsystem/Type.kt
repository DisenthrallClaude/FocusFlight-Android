package com.focusflight.core.designsystem

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import com.focusflight.core.data.FontChoice

/*
 * Bundled typefaces — all SIL Open Font License 1.1 (see assets/licenses/OFL.txt):
 *  Inter (Rasmus Andersson), Space Grotesk (Florian Karsten), Sora (Barber/Sora Sagano), Manrope (Mikhail Sharanda),
 *  JetBrains Mono, Noto Sans SC / 思源黑体 (Adobe + Google; subset to GB2312 level 1 + every Han character the app prints).
 */
val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
    Font(R.font.inter_800, FontWeight.ExtraBold),
)
val SpaceGrotesk = FontFamily(
    Font(R.font.spacegrotesk_500, FontWeight.Normal),
    Font(R.font.spacegrotesk_500, FontWeight.Medium),
    Font(R.font.spacegrotesk_600, FontWeight.SemiBold),
    Font(R.font.spacegrotesk_700, FontWeight.Bold),
    Font(R.font.spacegrotesk_700, FontWeight.ExtraBold),
)
val Sora = FontFamily(
    Font(R.font.sora_500, FontWeight.Normal),
    Font(R.font.sora_500, FontWeight.Medium),
    Font(R.font.sora_600, FontWeight.SemiBold),
    Font(R.font.sora_700, FontWeight.Bold),
    Font(R.font.sora_700, FontWeight.ExtraBold),
)
val Manrope = FontFamily(
    Font(R.font.manrope_400, FontWeight.Normal),
    Font(R.font.manrope_500, FontWeight.Medium),
    Font(R.font.manrope_600, FontWeight.SemiBold),
    Font(R.font.manrope_700, FontWeight.Bold),
    Font(R.font.manrope_700, FontWeight.ExtraBold),
)
val NotoSansSC = FontFamily(
    Font(R.font.notosanssc_400, FontWeight.Normal),
    Font(R.font.notosanssc_400, FontWeight.Medium),
    Font(R.font.notosanssc_700, FontWeight.SemiBold),
    Font(R.font.notosanssc_700, FontWeight.Bold),
    Font(R.font.notosanssc_700, FontWeight.ExtraBold),
)
val JetMono = FontFamily(
    Font(R.font.jbmono_400, FontWeight.Normal),
    Font(R.font.jbmono_500, FontWeight.Medium),
    Font(R.font.jbmono_700, FontWeight.Bold),
)

/** Font set chosen in Settings → Font. Snapshot state: every FFType call inside composition re-reads it. */
object FFFonts {
    var choice by mutableStateOf(FontChoice.Aviator)
    val display: FontFamily get() = when (choice) {
        FontChoice.Aviator -> SpaceGrotesk
        FontChoice.Modern -> Sora
        FontChoice.Classic -> Inter
        FontChoice.SourceHan -> NotoSansSC
        FontChoice.System -> FontFamily.SansSerif
    }
    val body: FontFamily get() = when (choice) {
        FontChoice.Aviator, FontChoice.Classic -> Inter
        FontChoice.Modern -> Manrope
        FontChoice.SourceHan -> NotoSansSC
        FontChoice.System -> FontFamily.SansSerif
    }
    /** Space Grotesk / Sora run wide: pull the tracking in a touch for large titles. */
    val displayTracking: Float get() = when (choice) { FontChoice.Aviator -> -0.026f; FontChoice.Modern -> -0.03f; else -> -0.018f }
}

object FFType {
    fun display(size: TextUnit) = TextStyle(
        fontFamily = FFFonts.display, fontWeight = FontWeight.Bold, fontSize = size,
        letterSpacing = FFFonts.displayTracking.em, lineHeight = size * 1.12,
    )
    fun title(size: TextUnit) = TextStyle(
        fontFamily = FFFonts.display, fontWeight = FontWeight.Normal, fontSize = size,
        letterSpacing = (-0.012).em, lineHeight = size * 1.2,
    )
    /** Body / UI labels, tabular figures so counters and times never jitter. */
    fun label(size: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontFamily = FFFonts.body, fontWeight = weight, fontSize = size,
        letterSpacing = 0.005.em, lineHeight = size * 1.15, fontFeatureSettings = "tnum",
    )
    fun mono(size: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontFamily = JetMono, fontWeight = weight, fontSize = size,
        letterSpacing = 0.em, lineHeight = size * 1.15,
    )
}
