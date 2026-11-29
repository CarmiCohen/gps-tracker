package com.jd.core.shared

/**
 * ISSUE-NOV5.0-O7: a row without a fix carries (0,0) on the wire and in the Monitor's store. Such rows are kept, since
 * they still carry status (NO_FIX), battery and events; every use of a row's position asks this first.
 */
fun isKnownPosition(lat: Double, lng: Double): Boolean = lat != 0.0 || lng != 0.0

fun LocationUpdate.hasPosition(): Boolean = isKnownPosition(lat, lng)

fun TrailPoint.hasPosition(): Boolean = isKnownPosition(lat, lng)
