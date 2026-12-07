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

/**
 * Round 4 · 阿里妈妈刀隶体 (Alimama DaoLiTi, © 淘宝（中国）软件有限公司) — free for commercial and embedded use per its
 * legal notice §3; §4 forbids splitting / modifying, so the official TTF ships unmodified (no subsetting).
 * See assets/licenses/AlimamaDaoLiTi-LICENSE.txt.
 */
val DaoLiTi = FontFamily(
    Font(R.font.alimama_daoliti, FontWeight.Normal), Font(R.font.alimama_daoliti, FontWeight.Medium),
    Font(R.font.alimama_daoliti, FontWeight.SemiBold), Font(R.font.alimama_daoliti, FontWeight.Bold), Font(R.font.alimama_daoliti, FontWeight.ExtraBold),
)
/** Brand title face: Limelight (Nicole Fally / Sorkin Type, SIL OFL 1.1) — art-deco, vintage airline poster. */
val Limelight = FontFamily(Font(R.font.limelight_400, FontWeight.Normal), Font(R.font.limelight_400, FontWeight.Bold))

/** Font set chosen in Settings → Font. Snapshot state: every FFType call inside composition re-reads it. */
object FFFonts {
    var choice by mutableStateOf(FontChoice.Lishu)
    /** Latin from Space Grotesk / Inter, Chinese from DaoLiTi (API 29+ custom fallback); DaoLiTi alone on older. */
    private var lishuDisplay: FontFamily? = null
    private var lishuBody: FontFamily? = null
    val brand: FontFamily get() = Limelight

    fun init(context: android.content.Context) {
        if (lishuBody != null) return
        if (android.os.Build.VERSION.SDK_INT >= 29) runCatching {
            val res = context.resources
            fun fam(id: Int) = android.graphics.fonts.FontFamily.Builder(android.graphics.fonts.Font.Builder(res, id).build()).build()
            val cjk = fam(R.font.alimama_daoliti)
            fun mix(latin: Int) = FontFamily(androidx.compose.ui.text.font.Typeface(
                android.graphics.Typeface.CustomFallbackBuilder(fam(latin)).addCustomFallback(cjk).build()))
            lishuDisplay = mix(R.font.spacegrotesk_600)
            lishuBody = mix(R.font.inter_500)
        }
    }
    val lishu: Boolean get() = choice == FontChoice.Lishu
    val display: FontFamily get() = when (choice) {
        FontChoice.Lishu -> lishuDisplay ?: DaoLiTi
        FontChoice.Aviator -> SpaceGrotesk
        FontChoice.Modern -> Sora
        FontChoice.Classic -> Inter
        FontChoice.SourceHan -> NotoSansSC
        FontChoice.System -> FontFamily.SansSerif
    }
    val body: FontFamily get() = when (choice) {
        FontChoice.Lishu -> lishuBody ?: DaoLiTi
        FontChoice.Aviator, FontChoice.Classic -> Inter
        FontChoice.Modern -> Manrope
        FontChoice.SourceHan -> NotoSansSC
        FontChoice.System -> FontFamily.SansSerif
    }
    /** Space Grotesk / Sora run wide: pull the tracking in a touch for large titles. */
    val displayTracking: Float get() = when (choice) { FontChoice.Aviator -> -0.026f; FontChoice.Modern -> -0.03f; else -> -0.018f }
}

object FFType {
    /** The Lishu mix is one typeface per role: never fake-bold it. */
    private val synth get() = if (FFFonts.lishu) androidx.compose.ui.text.font.FontSynthesis.None else androidx.compose.ui.text.font.FontSynthesis.All
    fun display(size: TextUnit) = TextStyle(
        fontFamily = FFFonts.display, fontWeight = FontWeight.Bold, fontSize = size, fontSynthesis = synth,
        letterSpacing = FFFonts.displayTracking.em, lineHeight = size * 1.12,
    )
    fun title(size: TextUnit) = TextStyle(
        fontFamily = FFFonts.display, fontWeight = FontWeight.Normal, fontSize = size, fontSynthesis = synth,
        letterSpacing = (-0.012).em, lineHeight = size * 1.2,
    )
    /** Body / UI labels, tabular figures so counters and times never jitter. */
    fun label(size: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontFamily = FFFonts.body, fontWeight = weight, fontSize = size, fontSynthesis = synth,
        letterSpacing = 0.005.em, lineHeight = size * 1.15, fontFeatureSettings = "tnum",
    )
    /** "Focus Flight" brand lockup (Limelight). */
    fun brand(size: TextUnit) = TextStyle(fontFamily = Limelight, fontWeight = FontWeight.Normal, fontSize = size, letterSpacing = 0.02.em, lineHeight = size * 1.1)
    fun mono(size: TextUnit, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontFamily = JetMono, fontWeight = weight, fontSize = size,
        letterSpacing = 0.em, lineHeight = size * 1.15,
    )
}
