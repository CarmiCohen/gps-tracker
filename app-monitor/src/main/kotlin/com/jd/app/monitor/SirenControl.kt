package com.jd.app.monitor

import com.jd.core.shared.AlertSettings

/**
 * The siren for this moment: the test plays the shared settings, an alarm its group's style (ISSUE-NOV22.10-O138);
 * nothing once the episode is over, by its 30 s or by Silence on the alarm screen, which keeps the alarms pending.
 * [sounding] are the pending alarms that are not silent (ISSUE-DEC4.0-O200).
 * [isQuiet] is the debug-only test switch (ISSUE-DEC2.13-O195): the same siren runs and logs, but inaudibly.
 */
fun sirenSoundNow(
    sounding: Set<AlarmType>,
    isEpisodeOver: Boolean,
    isTesting: Boolean,
    isQuiet: Boolean,
    settings: AlertSettings
): SirenSound? {
    val sound = when {
        isTesting -> settings.sirenSound()
        isEpisodeOver -> null
        else -> settings.sirenSoundFor(sounding)
    }
    return if (isQuiet) sound?.quieted() else sound
}

/** Gain 0 and the alarm stream left at the user's volume, no vibration (ISSUE-DEC2.13-O195). */
fun SirenSound.quieted(): SirenSound = copy(gain = 0f, forceMaxVolume = false, vibrate = false)

/** Quiet test siren: on for [minutes] (default 30, at most a day), off with 0 or less (ISSUE-DEC2.13-O195). */
fun quietUntil(minutes: Int?, nowMs: Long): Long? {
    val m = (minutes ?: QUIET_SIREN_DEFAULT_MINUTES).coerceAtMost(QUIET_SIREN_MAX_MINUTES)
    return if (m <= 0) null else nowMs + m * 60_000L
}

fun isQuietAt(quietUntilMs: Long?, nowMs: Long): Boolean = quietUntilMs != null && nowMs < quietUntilMs

const val QUIET_SIREN_DEFAULT_MINUTES = 30
const val QUIET_SIREN_MAX_MINUTES = 24 * 60
