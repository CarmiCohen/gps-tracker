package com.jd.core.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)

val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)

// System Colors
val StatusGreen = Color(0xFF4CAF50)
val StatusRed = Color(0xFFF44336)
val StatusYellow = Color(0xFFFFEB3B)
val StatusOrange = Color(0xFFFF9800)
val StatusGrey = Color(0xFF9E9E9E)
val BackgroundDark = Color(0xFF121212)
val SurfaceDark = Color(0xFF1E1E1E)

// Revolution Brand Palette
val Slate900 = Color(0xFF0F172A)
val Slate500 = Color(0xFF64748B)
val BrandGold = Color(0xFFF59E0B)
val Rose500 = Color(0xFFF43F5E)

// Device colors (ISSUE-NOV19.2-O123): one color per device in the HUD, the map, the launcher and the overlays.
// The Monitor is purple, far from the Sensor green and readable both on the dark screens and under white text.
val MonitorPurple = Color(0xFFA855F7)
val SensorGreen = Color(0xFF10B981)

/**
 * The colour of the app's own phone (ISSUE-DEC24.2-O291): the shared pages' headers, chips and buttons, and a graph of
 * this phone alone, take it, so the Sensor app's pages are green. Set by [RevolutionTheme]; the Monitor's for a test
 * screen without the theme.
 */
val LocalAppColor = staticCompositionLocalOf { MonitorPurple }

// Toolbar and map button colors (SIMP-NOV19.2-S1): named here so no screen writes a literal hex.
val InfoBlue = Color(0xFF3B82F6)
val GraphsBrown = Color(0xFFD2691E)
val MapToolBrown = Color(0xFFD2691E)

