package com.jd.core.shared

import java.util.Locale
import kotlin.math.abs

/**
 * The takes as one HTML page of timelines (ISSUE-DEC1.6-O188), written beside evaluation.txt: per take the motion
 * traces over time, the typed labels as training aligned them and the labels its leave-one-out decoding found, so a
 * wrong or poorly fitting take is seen at a glance. Hovering a label shows its times and score.
 */
object TakeTimeline {
    /** [typed]: the annotation aligned (null: too short); [found]: the leave-one-out decoding (null: not run). */
    class Take(val recording: MotionRecording, val typed: List<LabelSpan>?, val found: List<LabelSpan>?, val flags: String)

    private const val LEFT = 90
    private const val PLOT_WIDTH = 1000
    private const val TRACE_HEIGHT = 36
    private const val BAND_HEIGHT = 22
    private const val GAP = 4
    private const val AXIS_HEIGHT = 18
    private const val PAUSE_COLOR = "#f8bbd0"
    private const val UNKNOWN_COLOR = "#ffffff"

    val COLORS: Map<MotionLabel, String> = mapOf(
        MotionLabel.SIT to "#2e7d32", MotionLabel.STAND_UP to "#c62828", MotionLabel.SHIFT to "#f9a825",
        MotionLabel.STILL_SEATED to "#a5d6a7", MotionLabel.EMPTY to "#e0e0e0", MotionLabel.KNOCK to "#6a1b9a",
        MotionLabel.PHONE_HANDLED to "#0277bd", MotionLabel.OBJECT_ON to "#8d6e63", MotionLabel.OBJECT_OFF to "#d7ccc8",
        MotionLabel.SEATED_MOVE to "#ff7043", MotionLabel.CHAIR_MOVED to "#26a69a"
    )

    /**
     * One trace per feature, each scaled to its own maximum in the take, a grid row's value from its index and sample;
     * `settled`: how far the seat settled from where it was before each movement; pressure only where the phone has it,
     * with `pressure settled`: the size of each movement's settled pressure change in units of the barometer's noise.
     */
    private class Trace(val name: String, val signed: Boolean = false, val value: (Int, FeatureSample) -> Double?)

    private fun traces(grid: List<FeatureSample?>): List<Trace> {
        val raw = MotionRowFeatures.raw(grid)
        val base = listOf(
            Trace("energy") { _, s -> s.energy },
            Trace("vertical") { _, s -> abs(s.verticalPeak) },
            Trace("horizontal") { _, s -> s.horizontalPeak },
            Trace("tilt") { _, s -> abs(s.tiltDegrees) },
            Trace("settled") { i, _ -> raw[i]?.get(MotionRowFeatures.SETTLE_SHIFT) },
            // Each movement's integrated height (MovementShapeProbe.heightTrace): probed, not a feature.
            MovementShapeProbe.heightTrace(grid).let { h -> Trace("height cm", signed = true) { i, _ -> h[i] } }
        )
        val firstPressure = grid.firstNotNullOfOrNull { it?.pressureHPa } ?: return base
        return base + Trace("pressure") { _, s -> s.pressureHPa?.let { abs(it - firstPressure) } } +
            Trace("pressure settled") { i, _ -> raw[i]?.get(MotionRowFeatures.SETTLE_PRESSURE)?.let { abs(it) } }
    }

    fun html(takes: List<Take>, periodMs: Long = MotionRowFeatures.PERIOD_MS): String = buildString {
        append("<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\"><title>Recordings timelines</title>\n")
        append("<style>body{font-family:sans-serif;font-size:13px}h3{margin:18px 0 4px}.flag{color:#c62828}")
        append(".key{display:inline-block;padding:1px 6px;margin:2px;border:1px solid #999}</style></head><body>\n")
        append("<div>")
        COLORS.forEach { (label, color) -> append("<span class=\"key\" style=\"background:$color\">${label.name}</span>") }
        append("<span class=\"key\" style=\"background:$UNKNOWN_COLOR;border-style:dashed\">unknown</span>")
        append("<span class=\"key\" style=\"background:$PAUSE_COLOR\">sensor paused</span></div>\n")
        takes.forEach { take ->
            append("<h3>").append(escape(take.recording.name)).append(": ")
                .append(take.recording.annotation.joinToString(",")).append(" <span class=\"flag\">")
                .append(escape(take.flags)).append("</span></h3>\n")
            append(svg(take, periodMs)).append('\n')
        }
        append("</body></html>\n")
    }

    fun svg(take: Take, periodMs: Long = MotionRowFeatures.PERIOD_MS): String {
        val grid = MotionRowFeatures.grid(take.recording.samples, periodMs)
        val rows = maxOf(grid.size, take.typed?.lastOrNull()?.endRow ?: 0, take.found?.lastOrNull()?.endRow ?: 0, 1)
        fun x(row: Int) = LEFT + row.toDouble() * PLOT_WIDTH / rows
        val traces = traces(grid)
        val tracesHeight = traces.size * (TRACE_HEIGHT + GAP)
        val height = tracesHeight + 2 * (BAND_HEIGHT + GAP) + AXIS_HEIGHT
        val out = StringBuilder()
        out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${LEFT + PLOT_WIDTH + 10}\" height=\"$height\">")

        pauses(grid).forEach { (start, end) ->
            out.append("<rect x=\"${f(x(start))}\" y=\"0\" width=\"${f(x(end) - x(start))}\" height=\"$tracesHeight\" fill=\"$PAUSE_COLOR\">")
                .append("<title>sensor paused ${seconds(start, periodMs)}-${seconds(end, periodMs)} s</title></rect>")
        }
        traces.forEachIndexed { k, trace ->
            val top = k * (TRACE_HEIGHT + GAP)
            val values = grid.mapIndexed { i, s -> s?.let { trace.value(i, it) } }
            val max = values.filterNotNull().maxOfOrNull { abs(it) }?.takeIf { it > 0.0 } ?: 1.0
            out.append("<rect x=\"$LEFT\" y=\"$top\" width=\"$PLOT_WIDTH\" height=\"$TRACE_HEIGHT\" fill=\"none\" stroke=\"#ccc\"/>")
            out.append("<text x=\"4\" y=\"${top + 14}\">${trace.name}</text>")
            out.append("<text x=\"4\" y=\"${top + 28}\" fill=\"#777\">${if (trace.signed) "±" else "max "}${String.format(Locale.US, "%.3g", max)}</text>")
            // A signed trace: 0 in the middle, up positive.
            val zero = if (trace.signed) top + TRACE_HEIGHT / 2.0 else top + TRACE_HEIGHT.toDouble()
            val span = if (trace.signed) TRACE_HEIGHT / 2.0 else TRACE_HEIGHT.toDouble()
            if (trace.signed) out.append("<line x1=\"$LEFT\" y1=\"${f(zero)}\" x2=\"${LEFT + PLOT_WIDTH}\" y2=\"${f(zero)}\" stroke=\"#ddd\"/>")
            runs(values).forEach { run ->
                val points = run.joinToString(" ") { i -> "${f(x(i) + 0.5 * PLOT_WIDTH / rows)},${f(zero - values[i]!! / max * span)}" }
                out.append("<polyline points=\"$points\" fill=\"none\" stroke=\"#1565c0\" stroke-width=\"1\"/>")
            }
        }
        band(out, "typed", take.typed, tracesHeight, ::x, periodMs)
        band(out, "found", take.found, tracesHeight + BAND_HEIGHT + GAP, ::x, periodMs)

        val axisTop = tracesHeight + 2 * (BAND_HEIGHT + GAP)
        val totalSeconds = rows * periodMs / 1000.0
        val step = if (totalSeconds > 60) 10 else 5
        var second = 0
        while (second <= totalSeconds) {
            val tx = x((second * 1000 / periodMs).toInt())
            out.append("<line x1=\"${f(tx)}\" y1=\"$axisTop\" x2=\"${f(tx)}\" y2=\"${axisTop + 4}\" stroke=\"#555\"/>")
            out.append("<text x=\"${f(tx - 6)}\" y=\"${axisTop + 15}\" fill=\"#555\">$second</text>")
            second += step
        }
        out.append("<text x=\"4\" y=\"${axisTop + 15}\" fill=\"#555\">s</text>")
        return out.append("</svg>").toString()
    }

    private fun band(out: StringBuilder, name: String, spans: List<LabelSpan>?, top: Int, x: (Int) -> Double, periodMs: Long) {
        out.append("<text x=\"4\" y=\"${top + 15}\">$name</text>")
        if (spans == null) {
            out.append("<text x=\"${LEFT + 4}\" y=\"${top + 15}\" fill=\"#c62828\">${if (name == "typed") "too short for these labels" else "not decoded"}</text>")
            return
        }
        spans.forEach { s ->
            val left = x(s.startRow); val width = x(s.endRow) - left
            val fill = s.label?.let { COLORS.getValue(it) } ?: UNKNOWN_COLOR
            val dash = if (s.label == null) " stroke-dasharray=\"3,2\"" else ""
            val text = s.label?.name ?: "unknown"
            out.append("<g><rect x=\"${f(left)}\" y=\"$top\" width=\"${f(width)}\" height=\"$BAND_HEIGHT\" fill=\"$fill\" stroke=\"#555\"$dash/>")
            out.append("<title>$text ${seconds(s.startRow, periodMs)}-${seconds(s.endRow, periodMs)} s ${String.format(Locale.US, "%+.1f", s.meanLogRatio)}</title>")
            if (width >= 7.0 * text.length) out.append("<text x=\"${f(left + 3)}\" y=\"${top + 15}\" font-size=\"11\">$text</text>")
            out.append("</g>")
        }
    }

    /** The stretches [start, end) of missing rows. */
    fun pauses(grid: List<FeatureSample?>): List<Pair<Int, Int>> = runs(grid.map { if (it == null) 0.0 else null })
        .map { it.first() to it.last() + 1 }

    /** The runs of consecutive present values, as their indices. */
    private fun runs(values: List<Double?>): List<List<Int>> {
        val result = ArrayList<List<Int>>(); var current = ArrayList<Int>()
        values.forEachIndexed { i, v ->
            if (v != null) current += i else if (current.isNotEmpty()) { result += current; current = ArrayList() }
        }
        if (current.isNotEmpty()) result += current
        return result
    }

    private fun seconds(row: Int, periodMs: Long) = String.format(Locale.US, "%.1f", row * periodMs / 1000.0)
    private fun f(v: Double) = String.format(Locale.US, "%.1f", v)
    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
