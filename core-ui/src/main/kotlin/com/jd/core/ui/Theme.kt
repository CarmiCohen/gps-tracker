package com.jd.core.ui

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsEndWidth
import androidx.compose.foundation.layout.windowInsetsStartWidth
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80,
    background = BackgroundDark,
    surface = SurfaceDark
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40
)

/** The test tag of [SystemBarsFrame]'s safe area, where every screen is laid out. */
const val SAFE_AREA_TAG = "safe_area"

/** What draws behind the navigation bar: black, as before edge-to-edge. */
val SystemBarsBackground = Color.Black

/**
 * Edge-to-edge, which Android enforces from targetSdk 35 (ISSUE-DEC2.0-O189). Every activity calls it before
 * `setContent`; the navigation bar's icons stay light over [SystemBarsBackground] in both themes.
 */
fun ComponentActivity.enableAppEdgeToEdge() {
    enableEdgeToEdge(navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT))
}

/**
 * [appColor]: the colour of the app's own phone ([LocalAppColor], ISSUE-DEC24.2-O291); each activity names its own, the
 * default serves the test screens.
 */
@Composable
fun RevolutionTheme(
    appColor: Color = MonitorPurple,
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // The status bar shows the primary strip of SystemBarsFrame: light primary in the dark theme, so dark icons.
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography
    ) {
        CompositionLocalProvider(LocalAppColor provides appColor) {
            SystemBarsFrame(statusBarColor = colorScheme.primary, content = content)
        }
    }
}

/**
 * Lays every screen out in the safe area (ISSUE-DEC2.0-O189): edge-to-edge draws the window under the system
 * bars, and the screens were designed to sit between them. The status bar keeps its primary strip, the navigation
 * bar (at the bottom or, in landscape, a side) [SystemBarsBackground]; elsewhere the window background shows, as
 * before. `safeDrawing` holds the keyboard too, so a focused field stays above it (the activities with text fields
 * use `adjustResize`).
 */
@Composable
fun SystemBarsFrame(statusBarColor: Color, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(statusBarColor))
        val navigationBar = Modifier.background(SystemBarsBackground)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).then(navigationBar))
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().windowInsetsStartWidth(WindowInsets.navigationBars).then(navigationBar))
        Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().windowInsetsEndWidth(WindowInsets.navigationBars).then(navigationBar))
        Box(Modifier.fillMaxSize().safeDrawingPadding().testTag(SAFE_AREA_TAG)) {
            content()
        }
    }
}
