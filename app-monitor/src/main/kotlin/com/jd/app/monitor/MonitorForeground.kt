package com.jd.app.monitor

import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Whether one of the app's screens is visible (SIMP-NOV22.8-S2), from the process lifecycle: a locked screen or another
 * app in front is the background. The process lifecycle waits a moment before it reports a stop, so a rotation is no
 * background spell.
 */
@Singleton
class MonitorForeground @Inject constructor() {
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    init {
        // The lifecycle accepts observers on the main thread only.
        Handler(Looper.getMainLooper()).post {
            val lifecycle = ProcessLifecycleOwner.get().lifecycle
            lifecycle.addObserver(LifecycleEventObserver { _, _ ->
                _isForeground.value = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            })
        }
    }
}
