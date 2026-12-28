package com.jd.core.network

/**
 * The UTF-8 size of [text] without encoding it (ISSUE-DEC27.16-O352 (8)): the data counter guards the relay's
 * bandwidth, and Hebrew letters are two bytes each. A lone surrogate counts as the one '?' byte it is sent as.
 */
internal fun utf8Length(text: CharSequence): Long {
    var bytes = 0L
    var i = 0
    while (i < text.length) {
        val c = text[i]
        bytes += when {
            c.code < 0x80 -> 1
            c.code < 0x800 -> 2
            Character.isHighSurrogate(c) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1]) -> { i++; 4 }
            Character.isSurrogate(c) -> 1
            else -> 3
        }
        i++
    }
    return bytes
}
