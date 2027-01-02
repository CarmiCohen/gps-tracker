package com.jd.app.monitor

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.SignalingClient
import com.jd.core.network.internetAvailableFlow
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventLog
import com.jd.core.shared.LIST_SEPARATOR
import com.jd.core.shared.SensorRename
import com.jd.core.shared.SystemLogger
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import com.jd.core.ui.display
import com.jd.core.ui.isNetworkAvailable
import com.jd.core.ui.texts
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/** One siren episode sounds this long. */
private val SIREN_EPISODE = 30.seconds

/**
 * Raises the Monitor alarms while a tracker is paired: it keeps the [AlarmBook], sounds the siren for the
 * unacknowledged alarms that are not silent, and shows the alarm notification for every one, full-screen with the Red
 * alert screen box checked (ISSUE-DEC6.1-O204). Started by [MonitorSessionService], so alarms
 * work with the screen off or the app in the background.
 *
 * It reads the tracker's rows from the relay connection and, for alarm rows, from [PushedRows] as well
 * (ISSUE-NOV10.8-O86). The same row may come by both; the second copy changes nothing, see [newerReading].
 * The relay's pushed notice that the tracker went silent raises the same tracker-offline alarm as its own count.
 */
@Singleton
class MonitorAlarmEngine @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val signalingClient: SignalingClient,
    private val identityManager: ForensicIdentityManager,
    private val dataStore: MonitorDataStore,
    private val siren: SirenPlayer,
    private val pushedRows: PushedRows,
    private val eventLog: EventLog
) {
    private val _alarms = MutableStateFlow(AlarmBook())
    val alarms: StateFlow<AlarmBook> = _alarms.asStateFlow()

    private val sirenTest = MutableStateFlow(false)
    val isSirenOn: StateFlow<Boolean> = siren.isPlaying

    // True outside a siren episode: before the first, and after its 30 s, Silence, or its end (ISSUE-DEC4.0-O200).
    private val isEpisodeOver = MutableStateFlow(true)
    private var sirenTimeoutJob: Job? = null

    private val quietUntilMs = MutableStateFlow<Long?>(null)
    private var quietJob: Job? = null
    private val quietScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val acknowledgements = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    // The Sensor's last rename followed: a silence of its new ID from before it is stale (ISSUE-JAN1.2-O386).
    @Volatile private var followedRename: SensorRename? = null

    /** Set before the pairing follows [rename], so the new ID's alarm book never takes such a silence. */
    fun followRename(rename: SensorRename) {
        followedRename = rename
    }
    private var watchJob: Job? = null

    // Whether the alarm notification may be shown; true at the start, for one left by an earlier process (ISSUE-DEC30.0-O373).
    @Volatile private var isNotificationShown = true

    // A call holds the phone, and the alarm screen is in front (ISSUE-JAN2.5-O394).
    @Volatile private var isInCall = false
    @Volatile private var isAlarmScreenShown = false

    /** Told by [AlarmOverlayActivity] as it starts and stops being visible (ISSUE-JAN2.5-O394). */
    fun setAlarmScreenShown(shown: Boolean) {
        isAlarmScreenShown = shown
    }

    /** Starts watching in [scope]; a second call while watching does nothing. */
    @Synchronized
    fun watch(scope: CoroutineScope) {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            alarmBooks(
                target = identityManager.targetId,
                telemetry = merge(signalingClient.telemetryFlow, pushedRows.fresh(System::currentTimeMillis)),
                // The relay tells a joining Monitor of a silence still on (ISSUE-DEC24.0-O288).
                silences = merge(pushedRows.freshSilences(System::currentTimeMillis), signalingClient.sensorSilenceFlow)
                    .filter { followedRename?.outdatesSilence(it.trackerId, it.lastSensorTimeMs) != true },
                settings = dataStore.alertSettings,
                ticks = secondTicks(),
                acknowledgements = acknowledgements,
                // The real-time link: a stalled open socket is down, so its silence is the Monitor's side (ISSUE-DEC29.3-O369).
                isRelayConnected = signalingClient.linkStats.map { it.isConnected }.distinctUntilChanged(),
                relayAnsweredAtMs = signalingClient.relayAnsweredAtMs,
                // Told by the default-network callback, not polled (ISSUE-DEC28.12-O362).
                isLocalInternet = internetAvailableFlow(context) { isNetworkAvailable(context) },
                clock = System::currentTimeMillis
            ).onEach { book ->
                val previous = _alarms.value
                if (book.pending.map { it.type } != previous.pending.map { it.type }) {
                    SystemLogger.w("Alarm", "Pending alarms: ${book.pending.joinToString { it.type.name }}")
                }
                alarmEvents(previous, book, System.currentTimeMillis()).forEach { eventLog.record(it) }
                _alarms.value = book
                when (sirenEpisodeChange(previous, book)) {
                    SirenEpisodeChange.START -> sirenEpisode(true, this@launch)
                    SirenEpisodeChange.END -> sirenEpisode(false, this@launch)
                    SirenEpisodeChange.NONE -> Unit
                }
                showNotification(book, postAnew = notificationPostedAnew(previous, book))
                openAlarmScreenIfInUse(previous, book)
            }.launchIn(this)

            // The call's screen covers the alarm screen, and hanging up does not bring it back (ISSUE-JAN2.5-O394).
            callStateFlow(context).onEach { inCall ->
                val wasInCall = isInCall
                isInCall = inCall
                if (wasInCall && !inCall) showAlarmScreenAfterCall(_alarms.value)
            }.launchIn(this)

            combine(
                _alarms.map { book -> book.sounding.mapTo(mutableSetOf()) { it.type } }.distinctUntilChanged(),
                isEpisodeOver,
                sirenTest,
                quietUntilMs,
                dataStore.alertSettings
            ) { sounding, episodeOver, testing, quietUntil, settings ->
                sirenSoundNow(sounding, episodeOver, testing, isQuietAt(quietUntil, System.currentTimeMillis()), settings)
            }.distinctUntilChanged().onEach { sound ->
                if (sound != null) siren.play(sound) else siren.stop()
            }.launchIn(this)
        }
    }

    /**
     * Starts or ends a siren episode: each one sounds for at most 30 s. The over flag is cleared only when an episode
     * starts, so the siren never sees "needed and not over" from a book that is about to be acknowledged
     * (ISSUE-NOV10.7-O75: an acknowledgement after the 30 s used to chirp the siren). An ended episode is over, so
     * alarms that stop being silent later (Silent turned off) start no siren without a limit (ISSUE-DEC4.0-O200).
     */
    private fun sirenEpisode(needsSiren: Boolean, watching: CoroutineScope) {
        sirenTimeoutJob?.cancel()
        if (!needsSiren) {
            isEpisodeOver.value = true
            return
        }
        isEpisodeOver.value = false
        sirenTimeoutJob = watching.launch {
            delay(SIREN_EPISODE.inWholeMilliseconds)
            isEpisodeOver.value = true
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.SIREN_STOPPED_AFTER, SIREN_EPISODE.inWholeSeconds))
            showNotification(_alarms.value, postAnew = false)
        }
    }

    /** Stops watching and silences everything, as when the tracker is unpaired. */
    @Synchronized
    fun stop() {
        watchJob?.cancel()
        watchJob = null
        sirenTimeoutJob?.cancel()
        isEpisodeOver.value = true
        sirenTest.value = false
        siren.stop()
        _alarms.value = AlarmBook()
        NotificationManagerCompat.from(context).cancel(ALARM_NOTIFICATION_ID)
        isNotificationShown = false
    }

    /**
     * Silence on the alarm screen: ends this siren episode now, as its 30 s would, and keeps the alarms pending so
     * they can be read; the next episode (a newly raised alarm, or a repeat) sounds again.
     */
    fun silence() {
        if (!_alarms.value.needsSiren || isEpisodeOver.value) return
        sirenTimeoutJob?.cancel()
        isEpisodeOver.value = true
        eventLog.record(EventLevel.DETAIL, userText(UserTextKey.SIREN_SILENCED))
        showNotification(_alarms.value, postAnew = false)
    }

    /** Debug builds only, from adb: the quiet test siren for [minutes], off with 0 (ISSUE-DEC2.13-O195). */
    fun setQuietSiren(minutes: Int?) {
        val until = quietUntil(minutes, System.currentTimeMillis())
        quietJob?.cancel()
        quietUntilMs.value = until
        if (until == null) {
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.TEST_SIREN_QUIET_ENDED))
            return
        }
        eventLog.record(EventLevel.DETAIL, userText(UserTextKey.TEST_SIREN_QUIET_FOR, (until - System.currentTimeMillis() + 59_999) / 60_000))
        quietJob = quietScope.launch {
            delay(until - System.currentTimeMillis())
            quietUntilMs.value = null
            eventLog.record(EventLevel.DETAIL, userText(UserTextKey.TEST_SIREN_QUIET_ENDED))
        }
    }

    fun acknowledge() {
        acknowledgementEvent(_alarms.value)?.let { eventLog.record(it) }
        acknowledgements.tryEmit(Unit)
    }

    /** Starts or stops the siren test; true when it started. */
    fun toggleSirenTest(): Boolean = sirenTest.updateAndGet { !it }

    /**
     * ISSUE-DEC2.3-O191: on a phone in use, Android shows the full-screen notification only as a heads-up, so a new alarm
     * opens its screen itself; Android allows that from the background only with the overlay access ("Appear on top").
     */
    private fun openAlarmScreenIfInUse(previous: AlarmBook, book: AlarmBook) {
        val isInUse = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        when (alarmScreenStart(previous, book, isInUse, Settings.canDrawOverlays(context), isInCall)) {
            AlarmScreenStart.NONE, AlarmScreenStart.FULL_SCREEN -> Unit
            AlarmScreenStart.OPEN -> startAlarmScreen()
            AlarmScreenStart.NO_ACCESS ->
                eventLog.record(EventLevel.WARNING, userText(UserTextKey.ALARM_SCREEN_NOT_OPENED))
        }
    }

    /** When a call ends, the pending alarms' screen comes back in front (ISSUE-JAN2.5-O394). */
    private fun showAlarmScreenAfterCall(book: AlarmBook) {
        val isInUse = context.getSystemService(PowerManager::class.java)?.isInteractive == true
        when (alarmScreenAfterCall(book, isInUse, Settings.canDrawOverlays(context), isAlarmScreenShown)) {
            AlarmScreenStart.NONE -> return
            AlarmScreenStart.OPEN -> startAlarmScreen()
            AlarmScreenStart.FULL_SCREEN -> showNotification(book, postAnew = true)
            AlarmScreenStart.NO_ACCESS -> {
                eventLog.record(EventLevel.WARNING, userText(UserTextKey.ALARM_SCREEN_NOT_OPENED))
                return
            }
        }
        eventLog.record(EventLevel.DETAIL, userText(UserTextKey.ALARM_SCREEN_AFTER_CALL))
    }

    private fun startAlarmScreen() {
        try {
            context.startActivity(Intent(context, AlarmOverlayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: RuntimeException) {
            SystemLogger.w("Alarm", "Alarm screen could not open: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun showNotification(book: AlarmBook, postAnew: Boolean) {
        val manager = NotificationManagerCompat.from(context)
        if (book.pending.isEmpty()) {
            if (alarmNotificationCancelled(book, isNotificationShown)) manager.cancel(ALARM_NOTIFICATION_ID)
            isNotificationShown = false
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
        ) return
        val openAlarm = PendingIntent.getActivity(
            context, 0,
            Intent(context, AlarmOverlayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, MonitorApp.ALARM_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(context.getString(R.string.alarm_title))
            .setContentText(context.texts().let { texts -> book.pending.joinToString(LIST_SEPARATOR) { UserText(it.type.titleKey).display(texts) } })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAlarm)
            .apply { if (book.isAlertScreenOn) setFullScreenIntent(openAlarm, true) }
            .apply {
                // ISSUE-DEC27.6-O344: the siren can be silenced or the alarms acknowledged without the red screen.
                alarmNotificationActions(book, isSirenEpisodeOn = !isEpisodeOver.value).forEach { action ->
                    addAction(0, context.getString(action.labelRes), actionIntent(action))
                }
            }
            .build()
        if (postAnew) manager.cancel(ALARM_NOTIFICATION_ID)
        manager.notify(ALARM_NOTIFICATION_ID, notification)
        isNotificationShown = true
    }

    private fun actionIntent(action: AlarmNotificationAction): PendingIntent = PendingIntent.getBroadcast(
        context, action.ordinal + 1,
        Intent(context, AlarmActionReceiver::class.java).setAction(action.intentAction),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private companion object {
        const val ALARM_NOTIFICATION_ID = 2001
    }
}

/** What the engine does with the siren episode when the book changes (ISSUE-DEC3.6-O199). */
enum class SirenEpisodeChange { NONE, START, END }

/**
 * A newly raised alarm (or one raised again) starts a fresh 30 s siren episode, also while older alarms are still
 * unacknowledged after their episode ran out: a power loss after an ignored tilt must sound. The episode ends when
 * nothing it sounds for is pending. A growing tamper score keeps its type pending, so it starts no episode; nor does
 * a silent alarm (ISSUE-DEC4.0-O200).
 */
fun sirenEpisodeChange(previous: AlarmBook, book: AlarmBook): SirenEpisodeChange = when {
    book.newlySoundingTypes(previous).isNotEmpty() -> SirenEpisodeChange.START
    previous.needsSiren && !book.needsSiren -> SirenEpisodeChange.END
    else -> SirenEpisodeChange.NONE
}

/**
 * Whether the alarm notification is removed and posted anew (ISSUE-DEC22.4-O260): with an alarm type newly pending.
 * SystemUI launches the full-screen alarm screen only for a notification posted, never for an update, so a type joining
 * pending alarms would reach a locked phone with the siren but without its screen. The other changes (the texts, each
 * second) update the notification in place.
 */
fun notificationPostedAnew(previous: AlarmBook, book: AlarmBook): Boolean = book.newlyPendingTypes(previous).isNotEmpty()

/**
 * Whether the alarm notification is cancelled (ISSUE-DEC30.0-O373): only once nothing is pending and one may be shown,
 * not on every row of a quiet Sensor, each of which would be a needless call into the system.
 */
fun alarmNotificationCancelled(book: AlarmBook, isShown: Boolean): Boolean = book.pending.isEmpty() && isShown

/** The buttons of the alarm notification (ISSUE-DEC27.6-O344). */
enum class AlarmNotificationAction(val intentAction: String, val labelRes: Int) {
    SILENCE("com.jd.app.monitor.action.ALARM_SILENCE", R.string.alarm_silence),
    ACKNOWLEDGE("com.jd.app.monitor.action.ALARM_ACKNOWLEDGE", R.string.alarm_acknowledge);

    companion object {
        fun of(intentAction: String?): AlarmNotificationAction? = entries.firstOrNull { it.intentAction == intentAction }
    }
}

/**
 * The notification's buttons: Silence only while a siren episode sounds for a pending alarm, as [MonitorAlarmEngine.silence]
 * acts then only; Acknowledge whenever an alarm is pending.
 */
fun alarmNotificationActions(book: AlarmBook, isSirenEpisodeOn: Boolean): List<AlarmNotificationAction> = when {
    book.pending.isEmpty() -> emptyList()
    book.needsSiren && isSirenEpisodeOn -> listOf(AlarmNotificationAction.SILENCE, AlarmNotificationAction.ACKNOWLEDGE)
    else -> listOf(AlarmNotificationAction.ACKNOWLEDGE)
}

/**
 * What the engine does with the alarm screen (ISSUE-DEC2.3-O191): open it itself, report the missing overlay access,
 * or post the full-screen notification anew, which opens it on a phone not in use (ISSUE-JAN2.5-O394).
 */
enum class AlarmScreenStart { NONE, OPEN, NO_ACCESS, FULL_SCREEN }

/**
 * Opens the alarm screen when an alarm type became pending (newly raised, or raised again after an acknowledgement) while
 * the phone is in use; with the screen off the full-screen notification opens it. Without the overlay access Android
 * would block the start, so the engine reports that instead. Never with the Red alert screen box unchecked
 * (ISSUE-DEC6.1-O204). Never over a call's screen ([isInCall]): the notification's heads-up tells the alarm meanwhile,
 * and the call's end brings the screen ([alarmScreenAfterCall], ISSUE-JAN2.5-O394).
 */
fun alarmScreenStart(
    previous: AlarmBook,
    book: AlarmBook,
    isInUse: Boolean,
    canAppearOnTop: Boolean,
    isInCall: Boolean = false
): AlarmScreenStart {
    return when {
        book.newlyPendingTypes(previous).isEmpty() || !isInUse || !book.isAlertScreenOn || isInCall -> AlarmScreenStart.NONE
        canAppearOnTop -> AlarmScreenStart.OPEN
        else -> AlarmScreenStart.NO_ACCESS
    }
}

/**
 * When a call ends, any pending alarm's screen comes back (ISSUE-JAN2.5-O394): Android returns to what was shown before
 * the call, which the alarm screen raised during it, or covered by it, need not be. On a phone in use it opens itself;
 * otherwise the full-screen notification posted anew opens it. Nothing when it is already shown, or with the Red alert
 * screen box unchecked.
 */
fun alarmScreenAfterCall(book: AlarmBook, isInUse: Boolean, canAppearOnTop: Boolean, isScreenShown: Boolean): AlarmScreenStart =
    when {
        book.pending.isEmpty() || !book.isAlertScreenOn || isScreenShown -> AlarmScreenStart.NONE
        !isInUse -> AlarmScreenStart.FULL_SCREEN
        canAppearOnTop -> AlarmScreenStart.OPEN
        else -> AlarmScreenStart.NO_ACCESS
    }
