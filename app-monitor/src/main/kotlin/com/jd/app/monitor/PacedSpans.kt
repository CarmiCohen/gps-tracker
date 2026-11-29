package com.jd.app.monitor

/**
 * The Sensor [trackerId]'s sequence spans whose holes it left out on purpose while no Monitor was on screen
 * (SIMP-NOV22.8-S2): a hole inside one is no gap to request. Both ends of a span are rows the Sensor sent. Like
 * [TrailThinned] it keeps one tracker; another tracker's spans are replaced.
 */
data class PacedSpans(val trackerId: String, val spans: List<LongRange>)

/** The most spans kept; each background spell makes one, the oldest go first. */
const val MAX_PACED_SPANS = 500

/**
 * The spans of [trackerId] with the rows between [fromSeq] and [toSeq] paced; a span that reaches [fromSeq] grows, and
 * spans ending below [keepFromSeq] (the oldest stored row) are dropped.
 */
fun PacedSpans?.withPaced(trackerId: String, fromSeq: Long, toSeq: Long, keepFromSeq: Long = Long.MIN_VALUE): PacedSpans {
    val own = this?.takeIf { it.trackerId == trackerId }?.spans.orEmpty().filter { it.last >= keepFromSeq }
    val joined = own.firstOrNull { fromSeq <= it.last && toSeq >= it.first }
    val spans: List<LongRange> = if (joined == null) {
        own + listOf(fromSeq..toSeq)
    } else {
        own.map { if (it === joined) minOf(it.first, fromSeq)..maxOf(it.last, toSeq) else it }
    }
    return PacedSpans(trackerId, spans.sortedBy { it.first }.takeLast(MAX_PACED_SPANS))
}

/** Whether every row of [gap] lies strictly inside one paced span of [trackerId]. */
fun PacedSpans?.covers(trackerId: String, gap: SequenceGap): Boolean =
    this?.takeIf { it.trackerId == trackerId }?.spans.orEmpty().any { gap.firstMissing > it.first && gap.lastMissing < it.last }

/** Stored as `first-last` pairs joined by `;`. */
fun PacedSpans.encodeSpans(): String = spans.joinToString(";") { "${it.first}-${it.last}" }

fun decodeSpans(text: String): List<LongRange> = text.split(';').mapNotNull { pair ->
    val ends = pair.split('-')
    val first = ends.getOrNull(0)?.toLongOrNull()
    val last = ends.getOrNull(1)?.toLongOrNull()
    if (ends.size == 2 && first != null && last != null && first <= last) first..last else null
}
