package com.jd.app.monitor

import android.content.Context
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The phone rings or holds a call, a phone call or a VoIP one (ISSUE-JAN2.5-O394), by the audio mode, which needs no
 * permission: every mode above normal (ringtone, in call, in communication, call screening, redirects).
 */
fun isCallMode(mode: Int): Boolean = mode > AudioManager.MODE_NORMAL

/** Whether a call holds the phone now, told at once on API 31+, read once a second before it (ISSUE-JAN2.5-O394). */
fun callStateFlow(context: Context): Flow<Boolean> = callbackFlow {
    val audio = context.getSystemService(AudioManager::class.java)
    if (audio == null) {
        trySend(false)
        awaitClose()
        return@callbackFlow
    }
    trySend(isCallMode(audio.mode))
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val listener = AudioManager.OnModeChangedListener { mode -> trySend(isCallMode(mode)) }
        audio.addOnModeChangedListener(Runnable::run, listener)
        awaitClose { audio.removeOnModeChangedListener(listener) }
    } else {
        launch {
            while (isActive) {
                delay(1_000L)
                trySend(isCallMode(audio.mode))
            }
        }
        awaitClose()
    }
}.distinctUntilChanged()
