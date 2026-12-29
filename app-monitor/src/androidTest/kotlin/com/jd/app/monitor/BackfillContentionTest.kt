package com.jd.app.monitor

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jd.core.network.ForensicIdentityManager
import com.jd.core.network.IoDispatcher
import com.jd.core.network.SignalingClient
import com.jd.core.network.SocketFactory
import com.jd.core.shared.BackfillRequest
import com.jd.core.shared.BackfillResponse
import com.jd.core.shared.LocationUpdate
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject
import javax.inject.Singleton

/**
 * BackfillContentionTest: Audits the MonitorRepository under multi-peer backfill contention.
 * Verifies that redundant requests are minimized and data integrity is maintained.
 * Updated Nov2.25: Added high-latency simulation (>2000ms) to validate deduplication under pressure (GAP-REVOL38.2-G2).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackfillContentionTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var repository: MonitorRepository

    @Inject
    lateinit var signalingClient: SignalingClient

    private val testDeviceId = "test-sensor-123"

    @Inject
    lateinit var dataStore: MonitorDataStore

    @Before
    fun init() {
        hiltRule.inject()
        // A trail clear made on this phone must not drop the test rows (ISSUE-NOV17.7-O107).
        kotlinx.coroutines.runBlocking { dataStore.saveTrailClear(null) }
    }

    /**
     * Real time throughout: the repository works on Dispatchers.IO with real delays, which runTest's virtual clock
     * does not see. The second hole lies within the merge bridge of the answered first one (ISSUE-NOV29.33-O174).
     */
    @Test
    fun testBackfillDeduplicationWithLatency() = runBlocking {
        val mockClient = signalingClient as FakeSignalingClient
        
        // Use a list to capture all backfill requests sent by the repository
        val backfillRequests = mutableListOf<BackfillRequest>()
        val requestCapture = MutableSharedFlow<BackfillRequest>(extraBufferCapacity = 10)
        
        mockClient.onRequestBackfill = { req ->
            backfillRequests.add(req)
            requestCapture.tryEmit(req)
            true
        }

        // 1. Trigger a gap: Seq 0 exists (implicit), Seq 100 arrives.
        val update100 = LocationUpdate(
            deviceId = testDeviceId,
            sequenceId = 100L,
            timestamp = System.currentTimeMillis(),
            lat = 1.0,
            lng = 1.0
        )
        mockClient.emitTelemetry(update100)
        
        // Wait for the first request (1..99)
        val firstReq = withTimeout(10_000) { requestCapture.first() }
        assertEquals(1L, firstReq.startSequenceId)
        assertEquals(99L, firstReq.endSequenceId)

        // 2. Simulate High Network Latency: Delay the response by 2500ms
        // While waiting, multiple telemetry pulses arrive, each detecting the same gap.
        repeat(5) { i ->
            delay(500) // Total 2500ms
            val fillerUpdate = LocationUpdate(
                deviceId = testDeviceId,
                sequenceId = 101L + i,
                timestamp = System.currentTimeMillis(),
                lat = 1.1,
                lng = 1.1
            )
            mockClient.emitTelemetry(fillerUpdate)
        }

        // 3. Verify Deduplication
        // Repository must NOT have sent more than 1 request for the (1..99) range.
        val redundantRequests = backfillRequests.filter { it.startSequenceId == 1L && it.endSequenceId == 99L }
        assertEquals("Redundant backfill requests detected during latency period", 1, redundantRequests.size)

        // 4. Complete the backfill
        mockClient.emitBackfillResponse(BackfillResponse(firstReq.requestId, emptyList(), true))
        delay(100)

        // 5. Verify the gap is closed and future updates don't trigger backfill
        val update110 = LocationUpdate(
            deviceId = testDeviceId,
            sequenceId = 110L,
            timestamp = System.currentTimeMillis(),
            lat = 1.2,
            lng = 1.2
        )
        mockClient.emitTelemetry(update110)
        
        // This should trigger a backfill for 106..109 (since 105 was the last from the repeat loop)
        val secondReq = withTimeout(10_000) { requestCapture.first { it.startSequenceId == 106L } }
        assertEquals(109L, secondReq.endSequenceId)
    }

    /** SIMP-NOV22.8-S2: holes the Sensor's pacing left are not asked for; the hole of a lost paced row is. */
    @Test
    fun pacedHolesAreNotRequestedButALostRowsHoleIs() = runBlocking {
        val mockClient = signalingClient as FakeSignalingClient
        val requests = MutableSharedFlow<BackfillRequest>(extraBufferCapacity = 10)
        mockClient.onRequestBackfill = { requests.tryEmit(it) }
        val device = "test-sensor-paced"
        val startMs = System.currentTimeMillis()
        fun row(seq: Long, pacedFrom: Long?) =
            LocationUpdate(deviceId = device, sequenceId = seq, timestamp = startMs + seq * 1000L, lat = 1.0, lng = 1.0, pacedFromSeq = pacedFrom)

        mockClient.emitTelemetry(row(1L, null))
        mockClient.emitTelemetry(row(11L, 1L))
        mockClient.emitTelemetry(row(21L, 11L))
        mockClient.emitTelemetry(row(41L, 31L)) // Row 31 was lost.

        val request = withTimeout(10_000) { requests.first() }
        assertEquals(22L, request.startSequenceId)
        assertEquals(40L, request.endSequenceId)
    }
}

@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [
        com.jd.app.monitor.MonitorModule::class,
        com.jd.core.network.NetworkModule::class,
        com.jd.core.network.IdentityModule::class
    ]
)
object TestMonitorModule {
    /**
     * The tests' own identity file: `am instrument` keeps app data, so the tests must never write the
     * installed Monitor's pairing in [ForensicIdentityManager.FILE_NAME] (ISSUE-NOV12.6-O93).
     */
    const val TEST_IDENTITY_FILE = "forensic_identity_test.preferences_pb"

    @Provides
    @Singleton
    fun provideSignalingClient(): SignalingClient = FakeSignalingClient()

    /** Reset to the factory identity (`V`, unpaired) for each test, so no test's ID or pairing reaches the next (O250). */
    @Provides
    @Singleton
    fun provideForensicIdentityManager(): ForensicIdentityManager {
        return ForensicIdentityManager(ApplicationProvider.getApplicationContext(), TEST_IDENTITY_FILE).also {
            runBlocking { it.resetIdentity(com.jd.core.shared.ForensicIdentity.PREFIX_MONITOR) }
        }
    }

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun provideDatabase(): MonitorDatabase {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Room.inMemoryDatabaseBuilder(context, MonitorDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @Provides
    @Singleton
    fun provideTrailDao(db: MonitorDatabase) = db.trailDao()

    /** Tests run on an unlocked phone (ISSUE-DEC27.16-O354). */
    @Provides
    @Singleton
    fun provideUserUnlock(): UserUnlock = UserUnlock.unlocked()

    @Provides
    @Singleton
    fun provideMonitorDataStore(): MonitorDataStore = testMonitorDataStore(ApplicationProvider.getApplicationContext())

    /** The tests' own event file, so a run never writes into the installed Monitor's Events list (ISSUE-NOV10.8-O84). */
    @Provides
    @Singleton
    fun provideEventLog(): com.jd.core.shared.EventLog {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return com.jd.core.shared.EventLog(java.io.File(context.cacheDir, "event_log_test.jsonl"), com.jd.core.shared.EventSource.MONITOR)
    }

    /** The tests' own sample files, so a run never writes into the installed Monitor's Graphs (ISSUE-NOV10.8-O84 part 3). */
    @Provides
    @Singleton
    fun provideMonitorGraphs(): MonitorGraphs {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return MonitorGraphs(
            sensor = com.jd.core.shared.GraphHistory(java.io.File(context.cacheDir, "graph_history_sensor_test.jsonl")),
            own = com.jd.core.shared.GraphHistory(java.io.File(context.cacheDir, "graph_history_monitor_test.jsonl"))
        )
    }

    @Provides
    @Singleton
    fun provideMonitorRepository(
        trailDao: TrailDao,
        signalingClient: SignalingClient,
        dataStore: MonitorDataStore
    ): MonitorRepository {
        return MonitorRepository(trailDao, signalingClient, dataStore)
    }
}

/** The tests' own settings file, so a run never reads or changes the installed Monitor's `monitor_settings` (ISSUE-DEC17.4-O250). */
private val Context.testMonitorSettings by preferencesDataStore(name = TEST_MONITOR_SETTINGS_FILE)

const val TEST_MONITOR_SETTINGS_FILE = "monitor_settings_test"

/**
 * A [MonitorDataStore] on the tests' own file, emptied first, so each test starts from the default settings, but with
 * the Siren box off: a test that opens the real Monitor screen raises real alarms, and a run must never sound the
 * siren on the phone (ISSUE-DEC17.4-O250). A test that needs the siren on turns it on itself.
 */
fun testMonitorDataStore(context: Context): MonitorDataStore {
    runBlocking { context.testMonitorSettings.edit { it.clear() } }
    return MonitorDataStore(context.testMonitorSettings).also {
        runBlocking { it.saveAlertSettings(com.jd.core.shared.AlertSettings(globalMute = true)) }
    }
}

class FakeSignalingClient : SignalingClient {
    private val _isConnected = MutableStateFlow(true)
    override val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _telemetryFlow = MutableSharedFlow<LocationUpdate>(extraBufferCapacity = 64)
    override val telemetryFlow: Flow<LocationUpdate> = _telemetryFlow

    override val viewerStatusFlow: Flow<Boolean> = MutableStateFlow(false)

    private val _backfillRequestFlow = MutableSharedFlow<BackfillRequest>(extraBufferCapacity = 8)
    override val backfillRequestFlow: Flow<BackfillRequest> = _backfillRequestFlow

    private val _backfillResponseFlow = MutableSharedFlow<BackfillResponse>(extraBufferCapacity = 5000)
    override val backfillResponseFlow: Flow<BackfillResponse> = _backfillResponseFlow

    var onRequestBackfill: ((BackfillRequest) -> Boolean)? = null

    override suspend fun connect(url: String, deviceId: String, secret: String, installToken: String?, monitorPushTokens: List<String>) {}
    override fun disconnect() {}
    override fun dataBytesSent(): Long = 0
    override suspend fun sendTelemetry(update: LocationUpdate): Boolean = true
    override suspend fun sendTelemetryBatch(updates: List<LocationUpdate>): Boolean = true
    override fun sendLastWord(cause: com.jd.core.shared.SilenceCause) = Unit

    override suspend fun requestBackfill(request: BackfillRequest): Boolean {
        return onRequestBackfill?.invoke(request) ?: true
    }

    override suspend fun sendBackfill(requestId: String, updates: List<LocationUpdate>): Boolean = true

    override val geofenceFlow: Flow<com.jd.core.shared.GeofenceConfig> = MutableSharedFlow()
    override suspend fun sendGeofence(targetId: String, config: com.jd.core.shared.GeofenceConfig): Boolean = true
    override suspend fun shareGeofence(config: com.jd.core.shared.GeofenceConfig): Boolean = true
    override val sensorBehaviourFlow: Flow<com.jd.core.shared.SensorBehaviour> = MutableSharedFlow()
    override suspend fun sendSensorBehaviour(targetId: String, behaviour: com.jd.core.shared.SensorBehaviour): Boolean = true
    override suspend fun shareSensorBehaviour(behaviour: com.jd.core.shared.SensorBehaviour): Boolean = true
    override val sensorSetupFlow: StateFlow<com.jd.core.shared.SensorSetupReport?> = MutableStateFlow(null)
    override suspend fun sendSensorSetup(report: com.jd.core.shared.SensorSetupReport): Boolean = true
    override val sensorEventsFlow: Flow<com.jd.core.shared.SensorEventBatch> = MutableSharedFlow()
    override suspend fun sendSensorEvents(events: List<com.jd.core.shared.EventEntry>, completeAfterMs: Long?): Boolean = true
    override val eventsRequestFlow: Flow<Long> = MutableSharedFlow()
    override suspend fun requestSensorEvents(targetId: String, afterMs: Long): Boolean = true
    override fun registerPushToken(token: String) = Unit
    override val linkStats: StateFlow<com.jd.core.shared.LinkStats> = MutableStateFlow(com.jd.core.shared.LinkStats())
    override val relayAnsweredAtMs: StateFlow<Long> = MutableStateFlow(0L)
    override fun queuedRowCount(): Int = 0
    override val infoRequestFlow: Flow<Boolean> = MutableSharedFlow()
    override suspend fun requestSensorInfo(targetId: String, withSatellites: Boolean): Boolean = true
    override val sensorInfoFlow: StateFlow<com.jd.core.shared.ReceivedSensorInfo?> = MutableStateFlow(null)
    override suspend fun sendSensorInfo(info: com.jd.core.shared.SensorInfo): Boolean = true
    override val graphRequestFlow: Flow<com.jd.core.shared.GraphRequest> = MutableSharedFlow()
    override suspend fun requestGraphSamples(targetId: String, afterMs: Long, secondsAfterMs: Long?): Boolean = true
    override val graphSamplesFlow: Flow<com.jd.core.shared.SensorGraphBatch> = MutableSharedFlow()
    override suspend fun sendGraphSamples(samples: List<com.jd.core.shared.GraphSample>, compressed: Boolean, isSeconds: Boolean): Boolean = true
    override val monitorIdFlow: StateFlow<String?> = MutableStateFlow(null)
    override val seatTeachFlow: Flow<com.jd.core.shared.SeatTeachRequest> = MutableSharedFlow()
    override suspend fun sendSeatTeach(targetId: String, request: com.jd.core.shared.SeatTeachRequest): Boolean = true
    override val seatVerdictFlow: Flow<com.jd.core.shared.SeatVerdictRequest> = MutableSharedFlow()
    override suspend fun sendSeatVerdict(targetId: String, request: com.jd.core.shared.SeatVerdictRequest): Boolean = true
    override val monitorViewFlow: Flow<com.jd.core.network.MonitorView> = MutableSharedFlow()
    override suspend fun sendMonitorView(targetId: String, isForeground: Boolean): Boolean = true

    fun emitTelemetry(update: LocationUpdate) = deliver(_telemetryFlow, update)

    fun emitBackfillResponse(response: BackfillResponse) = deliver(_backfillResponseFlow, response)

    /**
     * A shared flow without replay drops a value nobody collects yet, and [MonitorRepository] starts collecting on
     * Dispatchers.IO only after it is created; so wait for its collector, and fail instead of dropping
     * (ISSUE-NOV12.6-O95).
     */
    private fun <T> deliver(flow: MutableSharedFlow<T>, value: T) {
        runBlocking { withTimeout(5_000) { flow.subscriptionCount.first { it > 0 } } }
        check(flow.tryEmit(value)) { "Buffer full, dropped $value" }
    }
}
