package com.focusflight.core.designsystem

import androidx.compose.ui.graphics.Color

/** FocusFlight palette — pure black/graphite monochrome, measured from the reference boards. */
object FFColors {
    val Space = Color(0xFF000000)          // background
    val Graphite900 = Color(0xFF0B0B0C)
    val Graphite850 = Color(0xFF121213)
    val Graphite800 = Color(0xFF18181A)    // card base
    val Graphite700 = Color(0xFF222224)    // capsule base
    val Graphite600 = Color(0xFF2C2C2E)
    val Graphite500 = Color(0xFF3A3A3C)
    val Steel400 = Color(0xFF6E6E73)       // secondary text ("Good evening!")
    val Steel300 = Color(0xFF8E8E93)       // tertiary / unselected labels
    val Steel200 = Color(0xFFAEAEB2)
    val Silver100 = Color(0xFFD9D9DC)
    val White = Color(0xFFFFFFFF)

    val HairlineTop = Color(0x2EFFFFFF)    // inner stroke, lit edge
    val HairlineBottom = Color(0x0FFFFFFF) // inner stroke, shadow edge
    val Shadow = Color(0xCC000000)

    // ---- round 3: a restrained accent family (aviation brass + night-ocean), used only for state ----
    /** Aviation brass — selection, the active route, membership. */
    val Brass = Color(0xFFD4B072)
    val BrassDeep = Color(0xFF9C7A42)
    val BrassLight = Color(0xFFF1DDB0)
    /** Amber — warnings, "boarding now", paused. */
    val Amber = Color(0xFFF0A83C)
    /** Night-ocean blue — water, secondary fills. */
    val Ocean = Color(0xFF16324F)
    val OceanLight = Color(0xFF2F5F8A)
    /** Cyan — live progress, in-flight telemetry. */
    val Cyan = Color(0xFF5ED6D0)
    val CyanDeep = Color(0xFF1F8C8A)
    val Danger = Color(0xFFE5484D)
}
