package com.jd.app.monitor

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
    @Inject lateinit var screenTracker: MonitorScreenTracker

    private var opensApp = false

    // Read when the alarm opens, while the map behind it is still started (ISSUE-DEC24.11-O305).
    private val mapBehind = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mapBehind.value = screenTracker.isMapBehind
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
                val overMap by mapBehind
                // Removing its own task brings back whatever was shown before the alarm (ISSUE-DEC19.0-O256), or the
                // Monitor when its acknowledgement asked to open it (ISSUE-DEC24.10-O302).
                LaunchedEffect(book.pending.isEmpty()) {
                    if (book.pending.isEmpty()) {
                        if (opensApp) startActivity(openMonitorIntent(this@AlarmOverlayActivity))
                        finishAndRemoveTask()
                    }
                }
                AlarmAlertScreen(
                    book.pending, trackerId, onAcknowledge = alarmEngine::acknowledge, onSilence = alarmEngine::silence,
                    // Over the map, going back already opens the Monitor: one acknowledgement (ISSUE-DEC24.11-O305).
                    onAcknowledgeAndOpen = if (overMap) null else ({ opensApp = true; alarmEngine.acknowledge() }),
                    seat = (settings?.activePlacement() ?: DEFAULT_SEAT_PLACEMENT).type
                )
            }
        }
    }

    // A call's screen over it stops it; the engine brings it back when the call ends (ISSUE-JAN2.5-O394).
    override fun onStart() {
        super.onStart()
        alarmEngine.setAlarmScreenShown(true)
    }

    override fun onStop() {
        alarmEngine.setAlarmScreenShown(false)
        super.onStop()
    }

    // Opened again from the background, it judges the screen behind it anew; while it shows, that screen is the same.
    override fun onNewIntent(intent: Intent) {
        val wasShown = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        super.onNewIntent(intent)
        if (!wasShown) mapBehind.value = screenTracker.isMapBehind
    }
}

/** Brings the Monitor's map to the front, in its own task, as its launcher icon does. */
fun openMonitorIntent(context: Context): Intent =
    Intent(context, MonitorActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
