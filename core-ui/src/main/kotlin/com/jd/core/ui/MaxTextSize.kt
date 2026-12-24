package com.jd.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** The largest text drawn inside a [MaxTextSize], in sp at the normal font scale; null for no limit. */
val LocalMaxTextSize = compositionLocalOf<Float?> { null }

/**
 * Texts inside that read [cappedTextSize] are drawn no larger than [maxSp] at the normal font scale, whatever the system
 * font scale (ISSUE-DEC24.10-O303: the map in landscape); off when [enabled] is false. A custom density cannot do it:
 * Compose measures text with the layout node's density, which keeps only its density and font scale.
 */
@Composable
fun MaxTextSize(maxSp: Float, enabled: Boolean = true, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMaxTextSize provides if (enabled) maxSp else null, content = content)
}

/** [size], made smaller where it would be drawn above the [MaxTextSize] around it. */
@Composable
fun cappedTextSize(size: TextUnit): TextUnit = capTextSize(size, LocalMaxTextSize.current, LocalDensity.current.fontScale)

/** [size] in sp, at most [maxSp] once scaled by [fontScale]; unchanged without a limit or when not in sp. */
fun capTextSize(size: TextUnit, maxSp: Float?, fontScale: Float): TextUnit {
    if (maxSp == null || !size.isSp) return size
    val limit = maxSp / fontScale
    return if (size.value > limit) limit.sp else size
}
