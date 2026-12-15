package com.jd.core.shared

/**
 * SystemLogger: shared logging for every module. core-shared has no Android dependency, so each app sets
 * [logDelegate] (Logcat); no copy is kept in memory, as no screen shows these lines (ISSUE-DEC15.7-O245).
 */
object SystemLogger {

    /** Platform delegate, e.g. Logcat; null (tests, plain JVM) drops the line. */
    var logDelegate: ((level: String, tag: String, message: String) -> Unit)? = null

    fun log(level: String, tag: String, message: String) {
        logDelegate?.invoke(level, tag, message)
    }

    fun i(tag: String, message: String) = log("I", tag, message)
    fun e(tag: String, message: String) = log("E", tag, message)
    fun w(tag: String, message: String) = log("W", tag, message)
}
