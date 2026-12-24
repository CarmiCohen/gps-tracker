package com.jd.core.shared

/** Records the test event [message] as a [plainText]: the log takes events by key only (ISSUE-DEC23.2-O272). */
fun EventRecorder.record(level: EventLevel, message: String, kind: String? = null, atMs: Long? = null): String =
    record(level, plainText(message), kind, atMs)
