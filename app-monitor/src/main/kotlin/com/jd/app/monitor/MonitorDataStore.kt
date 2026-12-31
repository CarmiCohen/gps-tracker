package com.jd.app.monitor

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

import com.jd.core.shared.AlertSettings
import com.jd.core.shared.BackupStoreFile
import com.jd.core.shared.GeofenceConfig
import com.jd.core.shared.SensorBehaviour
import com.jd.core.shared.importedOver
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The store's file; the backup rules in res/xml name it too. */
const val MONITOR_SETTINGS_FILE = "monitor_settings.preferences_pb"

/**
 * The Monitor's settings, in device-protected storage: the session reads them before the phone's first unlock
 * (ISSUE-DEC27.16-O354). One store per process, as DataStore needs.
 */
val Context.monitorDataStore: DataStore<Preferences>
    get() = MonitorSettingsStore.get(this)

private object MonitorSettingsStore {
    @Volatile private var instance: DataStore<Preferences>? = null

    fun get(context: Context): DataStore<Preferences> = instance ?: synchronized(this) {
        instance ?: run {
            val app = context.applicationContext
            val protectedContext = app.createDeviceProtectedStorageContext()
            PreferenceDataStoreFactory.create(
                migrations = listOf(SirenTypeIntoAlertSettingsMigration),
                produceFile = { monitorSettingsFile(app.filesDir, protectedContext.filesDir) }
            ).also { instance = it }
        }
    }
}

/**
 * The settings file under [protectedFilesDir]; an installed Monitor's file, where `preferencesDataStore` kept it in
 * credential-protected storage, is moved there once.
 */
internal fun monitorSettingsFile(credentialFilesDir: java.io.File, protectedFilesDir: java.io.File): java.io.File =
    BackupStoreFile.moveIfNeeded(
        legacy = java.io.File(credentialFilesDir, "datastore/$MONITOR_SETTINGS_FILE"),
        target = BackupStoreFile.location(protectedFilesDir, MONITOR_SETTINGS_FILE)
    )

/** The stored [AlertSettings] as JSON. */
internal val ALERT_SETTINGS_KEY = stringPreferencesKey("alert_settings_json")

/** The siren type's own key before SIMP-NOV7.3-S1; now [AlertSettings.sirenType] is the only copy. */
internal val LEGACY_SIREN_TYPE_KEY = stringPreferencesKey("siren_type")

/** A field a later version removed is skipped, so it never resets every alarm setting to the defaults (ISSUE-DEC23.9-O278). */
private val alertSettingsJson = Json { ignoreUnknownKeys = true }

internal fun decodeAlertSettings(json: String?): AlertSettings =
    json?.takeIf { it.isNotBlank() }?.let { runCatching { alertSettingsJson.decodeFromString<AlertSettings>(it) }.getOrNull() } ?: AlertSettings()

/**
 * Moves an installed Monitor's [LEGACY_SIREN_TYPE_KEY] into its stored [AlertSettings] once, on the first read
 * (SIMP-NOV7.3-S1). The Sensor's revision is kept: the siren type is not the Sensor's part.
 */
internal object SirenTypeIntoAlertSettingsMigration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = LEGACY_SIREN_TYPE_KEY in currentData

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        val sirenType = currentData[LEGACY_SIREN_TYPE_KEY] ?: return@apply
        this[ALERT_SETTINGS_KEY] = Json.encodeToString(decodeAlertSettings(currentData[ALERT_SETTINGS_KEY]).copy(sirenType = sirenType))
        remove(LEGACY_SIREN_TYPE_KEY)
    }.toPreferences()

    override suspend fun cleanUp() = Unit
}

/**
 * MonitorDataStore: Persistent settings for the Watcher application.
 * UI and application settings only; the identity and the followed Sensor are in ForensicIdentityManager.
 * [store] is the app's `monitor_settings`; the device tests pass their own, so they neither read nor change the
 * installed Monitor's trail marks and settings (ISSUE-DEC17.4-O250).
 */
class MonitorDataStore(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.monitorDataStore)

    /** Each stored state of the settings, the current one first; a backup request follows it (ISSUE-DEC30.0-O372). */
    val changes: Flow<Unit> = store.data.map { }

    private val relayUrlKey = stringPreferencesKey("relay_url")
    private val isDndBypassEnabledKey = booleanPreferencesKey("dnd_bypass_enabled")
    private val alertSettingsKey = ALERT_SETTINGS_KEY
    private val geofenceKey = stringPreferencesKey("geofence_json")
    private val trailClearTrackerKey = stringPreferencesKey("trail_clear_tracker")
    private val trailClearAtKey = longPreferencesKey("trail_clear_at_ms")
    private val trailThinnedTrackerKey = stringPreferencesKey("trail_thinned_tracker")
    private val trailThinnedUpToKey = longPreferencesKey("trail_thinned_up_to_ms")
    private val notifiedSetupWarningsKey = stringSetPreferencesKey("notified_setup_warnings")
    private val pacedTrackerKey = stringPreferencesKey("paced_tracker")
    private val pacedSpansKey = stringPreferencesKey("paced_spans")
    private val mapSpanKey = stringPreferencesKey("map_span")
    private val mapSpanScopeKey = stringPreferencesKey("map_span_scope")
    private val archiveFolderKey = stringPreferencesKey("archive_folder")
    private val archiveMarksKey = stringPreferencesKey("archive_marks")

    /**
     * The Sensor phone warnings the last setup notification covered, so each one is notified once, also across
     * restarts of the Monitor (ISSUE-NOV10.8-O86, user decision 2026-11-18).
     */
    val notifiedSetupWarnings: Flow<Set<String>> = store.data.map { it[notifiedSetupWarningsKey] ?: emptySet() }

    suspend fun saveNotifiedSetupWarnings(warnings: Set<String>) {
        store.edit { it[notifiedSetupWarningsKey] = warnings }
    }

    /** The user's last trail clear, or null (ISSUE-NOV17.7-O107). */
    val trailClear: Flow<TrailClear?> = store.data.map { prefs ->
        val trackerId = prefs[trailClearTrackerKey]
        val atMs = prefs[trailClearAtKey]
        if (trackerId != null && atMs != null) TrailClear(trackerId, atMs) else null
    }

    /** Stores [clear]; null forgets the last one, so a new pairing gets the Sensor's whole history again. */
    suspend fun saveTrailClear(clear: TrailClear?) {
        store.edit { prefs ->
            if (clear == null) {
                prefs.remove(trailClearTrackerKey)
                prefs.remove(trailClearAtKey)
            } else {
                prefs[trailClearTrackerKey] = clear.trackerId
                prefs[trailClearAtKey] = clear.atMs
            }
        }
    }

    /** How far the Sensor's stored trail was thinned, or null (ISSUE-NOV27.1-O168). */
    val trailThinned: Flow<TrailThinned?> = store.data.map { prefs ->
        val trackerId = prefs[trailThinnedTrackerKey]
        val upToMs = prefs[trailThinnedUpToKey]
        if (trackerId != null && upToMs != null) TrailThinned(trackerId, upToMs) else null
    }

    suspend fun saveTrailThinned(mark: TrailThinned?) {
        store.edit { prefs ->
            if (mark == null) {
                prefs.remove(trailThinnedTrackerKey)
                prefs.remove(trailThinnedUpToKey)
            } else {
                prefs[trailThinnedTrackerKey] = mark.trackerId
                prefs[trailThinnedUpToKey] = mark.upToMs
            }
        }
    }

    /** The Sensor's spans of rows paced on purpose, or null (SIMP-NOV22.8-S2). */
    val pacedSpans: Flow<PacedSpans?> = store.data.map { prefs ->
        val trackerId = prefs[pacedTrackerKey]
        val spans = prefs[pacedSpansKey]
        if (trackerId != null && spans != null) PacedSpans(trackerId, decodeSpans(spans)) else null
    }

    /** Adds the paced rows between [fromSeq] and [toSeq] of [trackerId] in one read and write, as [withPaced] does. */
    suspend fun addPacedSpan(trackerId: String, fromSeq: Long, toSeq: Long, keepFromSeq: Long) {
        store.edit { prefs ->
            val stored = prefs[pacedTrackerKey]?.let { id -> PacedSpans(id, decodeSpans(prefs[pacedSpansKey].orEmpty())) }
            val updated = stored.withPaced(trackerId, fromSeq, toSeq, keepFromSeq)
            prefs[pacedTrackerKey] = updated.trackerId
            prefs[pacedSpansKey] = updated.encodeSpans()
        }
    }

    /** The map's SPAN choice, kept across restarts (ISSUE-DEC3.1-O197); an unknown stored name falls back to the default. */
    val mapSpan: Flow<MapSpanChoice> = store.data.map { prefs ->
        MapSpanChoice.fromStored(prefs[mapSpanKey], prefs[mapSpanScopeKey])
    }

    suspend fun saveMapSpan(choice: MapSpanChoice) {
        store.edit { prefs ->
            prefs[mapSpanKey] = choice.storedSpan
            prefs[mapSpanScopeKey] = choice.storedScope
        }
    }

    /** The daily trail archive's folder, a tree uri the user picked, or null when none is picked (ISSUE-NOV25.22-O145). */
    val archiveFolder: Flow<String?> = store.data.map { it[archiveFolderKey] }

    suspend fun saveArchiveFolder(uri: String?) {
        store.edit { prefs -> if (uri == null) prefs.remove(archiveFolderKey) else prefs[archiveFolderKey] = uri }
    }

    /** Per trail, which days are written to the archive ([ArchiveMark], ISSUE-NOV25.22-O145). */
    val archiveMarks: Flow<Map<String, ArchiveMark>> = store.data.map { decodeArchiveMarks(it[archiveMarksKey]) }

    /** Changes the archive marks in one read and write, so a backfill's dirty days and the archiver's progress do not race. */
    suspend fun updateArchiveMarks(change: (Map<String, ArchiveMark>) -> Map<String, ArchiveMark>) {
        store.edit { prefs -> prefs[archiveMarksKey] = encodeArchiveMarks(change(decodeArchiveMarks(prefs[archiveMarksKey]))) }
    }

    val relayUrl: Flow<String?> = store.data.map { it[relayUrlKey] }
    val isDndBypassEnabled: Flow<Boolean> = store.data.map { it[isDndBypassEnabledKey] ?: false }

    val alertSettings: Flow<AlertSettings> = store.data.map { prefs -> decodeAlertSettings(prefs[alertSettingsKey]) }

    /** The user's Home Points and radius; the Monitor is their source and the Sensor enforces them (ISSUE-NOV8.13-O51). */
    val geofence: Flow<GeofenceConfig> = store.data.map { prefs -> decodeGeofence(prefs[geofenceKey]) }

    /**
     * Applies [change] to the stored geofence and stamps a new revision, so the Sensor takes it over any older copy;
     * returns the geofence before and after, for the Events (ISSUE-DEC4.0-O201).
     */
    suspend fun editGeofence(
        nowMs: Long = System.currentTimeMillis(),
        change: (GeofenceConfig) -> GeofenceConfig
    ): Pair<GeofenceConfig, GeofenceConfig> {
        lateinit var edit: Pair<GeofenceConfig, GeofenceConfig>
        store.edit { prefs ->
            val current = decodeGeofence(prefs[geofenceKey])
            val changed = change(current).revisedAfter(current, nowMs)
            prefs[geofenceKey] = Json.encodeToString(changed)
            edit = current to changed
        }
        return edit
    }

    /**
     * Stores [config], received from the Sensor or another Monitor, with its own revision when it is newer than the
     * stored one, so this Monitor shows and edits the one shared set (ISSUE-NOV22.7-O134); returns true when stored.
     */
    suspend fun adoptGeofence(config: GeofenceConfig): Boolean {
        var stored = false
        store.edit { prefs ->
            if (config.supersedes(decodeGeofence(prefs[geofenceKey]))) {
                prefs[geofenceKey] = Json.encodeToString(config)
                stored = true
            }
        }
        return stored
    }

    private fun decodeGeofence(json: String?): GeofenceConfig =
        json?.let { runCatching { Json.decodeFromString<GeofenceConfig>(it) }.getOrNull() } ?: GeofenceConfig()

    suspend fun saveRelayUrl(url: String) {
        store.edit { it[relayUrlKey] = url }
    }

    suspend fun setDndBypass(enabled: Boolean) {
        store.edit { it[isDndBypassEnabledKey] = enabled }
    }

    /**
     * Takes [behaviour], received from the Sensor or another Monitor, as the Sensor part of the stored settings, with its
     * own revision, when it is newer, so this Monitor alarms by the one shared detection set (ISSUE-DEC23.20-O287);
     * returns true when taken.
     */
    suspend fun adoptSensorBehaviour(behaviour: SensorBehaviour): Boolean {
        var taken = false
        store.edit { prefs ->
            val current = decodeAlertSettings(prefs[alertSettingsKey])
            if (behaviour.supersedes(current.sensorBehaviour())) {
                prefs[alertSettingsKey] = Json.encodeToString(current.adopting(behaviour))
                taken = true
            }
        }
        return taken
    }

    /**
     * Stores [settings]; a change to the Sensor's part gets a new revision, so the Sensor takes it over any older copy
     * (ISSUE-NOV10.8-O83). The revision is taken from the stored settings, not from [settings], which may be stale.
     * Returns the settings stored before, for the Events (ISSUE-DEC4.0-O201).
     */
    suspend fun saveAlertSettings(settings: AlertSettings, nowMs: Long = System.currentTimeMillis()): AlertSettings {
        var before = AlertSettings()
        store.edit { prefs ->
            before = decodeAlertSettings(prefs[alertSettingsKey])
            prefs[alertSettingsKey] = Json.encodeToString(settings.revisedAfter(before, nowMs))
        }
        return before
    }

    /** [file] with the stored settings filled in (ISSUE-NOV10.8-O80). */
    suspend fun exportInto(file: MonitorSettingsFile): MonitorSettingsFile {
        val prefs = store.data.first()
        return file.copy(
            relayUrl = prefs[relayUrlKey],
            dndBypass = prefs[isDndBypassEnabledKey] ?: false,
            alertSettings = decodeAlertSettings(prefs[alertSettingsKey]),
            geofence = decodeGeofence(prefs[geofenceKey])
        )
    }

    /**
     * Replaces the stored settings with [file]'s in one edit. The alert settings and the geofence get new revisions, so
     * the Sensor takes them over the copies it holds (ISSUE-NOV10.8-O80).
     */
    suspend fun importFrom(file: MonitorSettingsFile, nowMs: Long = System.currentTimeMillis()) {
        store.edit { prefs ->
            val relayUrl = file.relayUrl
            if (relayUrl == null) prefs.remove(relayUrlKey) else prefs[relayUrlKey] = relayUrl
            prefs[isDndBypassEnabledKey] = file.dndBypass
            prefs[alertSettingsKey] = Json.encodeToString(file.alertSettings.importedOver(decodeAlertSettings(prefs[alertSettingsKey]), nowMs))
            prefs[geofenceKey] = Json.encodeToString(file.geofence.importedOver(decodeGeofence(prefs[geofenceKey]), nowMs))
        }
    }
}

