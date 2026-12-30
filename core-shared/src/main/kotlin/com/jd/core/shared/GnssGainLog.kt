package com.jd.core.shared

/**
 * Which GNSS gain readings reach the log (ISSUE-DEC30.0-O374): a band's gain wanders several dB each second on some
 * chips, so a line for every 1 dB step floods the log. A reading is logged only when a band leaves the range it held
 * in the last summary window and so far in this one by [MARGIN_DB] or more (a jammer's sharp drop, its end), and every
 * [WINDOW_MS] one summary gives each band's range, which the field checks of the jamming detectors (O296, O336) read.
 * Not thread-safe: one caller, the GNSS callback thread.
 */
class GnssGainLog {
    private data class Range(val min: Float, val max: Float) {
        fun with(db: Float) = Range(minOf(min, db), maxOf(max, db))
        fun isOutside(db: Float) = db <= min - MARGIN_DB || db >= max + MARGIN_DB
    }

    private var windowStartMs: Long? = null
    private var window = emptyMap<Int, Range>()
    private var lastWindow = emptyMap<Int, Range>()

    /** The line to log for [gains] (band in MHz to dB) read at [nowMs], or null. */
    fun onGains(gains: Map<Int, Float>, nowMs: Long): String? {
        if (gains.isEmpty()) return null
        val start = windowStartMs ?: nowMs.also { windowStartMs = it }
        val changed = gains.any { (band, db) ->
            val known = listOfNotNull(window[band], lastWindow[band])
            known.isNotEmpty() && known.reduce { a, b -> Range(minOf(a.min, b.min), maxOf(a.max, b.max)) }.isOutside(db)
        }
        window = window + gains.mapValues { (band, db) -> window[band]?.with(db) ?: Range(db, db) }
        if (nowMs - start >= WINDOW_MS) {
            val summary = "GNSS gain control over ${(nowMs - start) / 60_000} min: " +
                window.entries.sortedBy { it.key }.joinToString { (band, range) ->
                    "$band MHz ${format(range.min)} to ${format(range.max)} dB (now ${gains[band]?.let(::format) ?: "-"})"
                }
            lastWindow = window
            window = emptyMap()
            windowStartMs = nowMs
            return summary
        }
        return if (changed) "GNSS gain control changed: " + gains.entries.joinToString { "${it.key} MHz ${format(it.value)} dB" } else null
    }

    private fun format(db: Float) = "%.1f".format(java.util.Locale.ROOT, db)

    companion object {
        const val MARGIN_DB = 1f
        const val WINDOW_MS = 10 * 60_000L
    }
}
