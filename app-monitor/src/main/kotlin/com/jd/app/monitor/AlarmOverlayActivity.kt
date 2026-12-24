package com.jd.app.monitor

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.shared.DEFAULT_SEAT_PLACEMENT
import com.jd.core.shared.activePlacement
import com.jd.core.ui.RevolutionTheme
import com.jd.core.ui.enableAppEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The alarm shown over the lock screen by the full-screen alarm notification. It shows the engine's pending
 * alarms and closes once none is left, so opening it without an alarm shows nothing.
 */
@AndroidEntryPoint
class AlarmOverlayActivity : ComponentActivity() {

    @Inject lateinit var alarmEngine: MonitorAlarmEngine
    @Inject lateinit var identityManager: ForensicIdentityManager
    @Inject lateinit var dataStore: MonitorDataStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        enableAppEdgeToEdge()

        setContent {
            RevolutionTheme(appColor = com.jd.core.ui.MonitorPurple) {
                val book by alarmEngine.alarms.collectAsStateWithLifecycle()
                val trackerId by identityManager.targetId.collectAsStateWithLifecycle(initialValue = null)
                val settings by dataStore.alertSettings.collectAsStateWithLifecycle(initialValue = null)
                // Removing its own task brings back whatever was shown before the alarm (ISSUE-DEC19.0-O256).
                LaunchedEffect(book.pending.isEmpty()) {
                    if (book.pending.isEmpty()) finishAndRemoveTask()
                }
                AlarmAlertScreen(
                    book.pending, trackerId, onAcknowledge = alarmEngine::acknowledge, onSilence = alarmEngine::silence,
                    seat = (settings?.activePlacement() ?: DEFAULT_SEAT_PLACEMENT).type
                )
            }
        }
    }
}
