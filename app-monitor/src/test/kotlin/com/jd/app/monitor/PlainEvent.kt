package com.jd.app.monitor

import com.jd.core.shared.EventLevel

/** An event as the tests compare it: its English message instead of its text by key. */
data class PlainEvent(val level: EventLevel, val message: String, val atMs: Long? = null, val kind: String? = null)

fun LoggedEvent.plain(): PlainEvent = PlainEvent(level, message, atMs, kind)

@JvmName("plainOrNull")
fun LoggedEvent?.plain(): PlainEvent? = this?.plain()

fun List<LoggedEvent>.plain(): List<PlainEvent> = map { it.plain() }
