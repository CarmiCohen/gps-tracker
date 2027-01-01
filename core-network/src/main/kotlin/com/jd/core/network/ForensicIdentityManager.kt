package com.jd.core.network

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jd.core.shared.BackupStoreFile
import com.jd.core.shared.ForensicIdentity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ForensicIdentityManager: the identity of the Sensor and the Monitor and the followed Sensor.
 * Hashed hardware-bound ID; one DataStore per file, since two instances on one file throw.
 * The store file is a parameter, so instrumented tests use their own file and never
 * touch the installed app's pairing (ISSUE-NOV12.6-O93).
 * The store is in files/datastore so Auto Backup copies the pairing; an older file is
 * moved once from no_backup (ISSUE-NOV10.8-O80 part 2).
 */
@Singleton
class ForensicIdentityManager(context: Context, fileName: String) {

    /** The app's own identity store. */
    @Inject constructor(context: Context) : this(context, FILE_NAME)

    private val protectedContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        context.createDeviceProtectedStorageContext()
    } else context

    private val dataStore: DataStore<Preferences> = DataStoreSingleton.getInstance(protectedContext, fileName)
    
    private val selfIdKey = stringPreferencesKey("forensic_id")
    private val saltKey = stringPreferencesKey("identity_salt")
    private val targetIdKey = stringPreferencesKey("target_forensic_id")

    /** Each stored state of the identity, the current one first; a backup request follows it (ISSUE-DEC30.0-O372). */
    val changes: Flow<Unit> = dataStore.data.map { }

    /**
     * Flow of this device's forensic identity; only its changes, not every edit of the store (ISSUE-JAN1.0-O382).
     */
    val selfId: Flow<String> = dataStore.data.map { prefs ->
        prefs[selfIdKey] ?: ForensicIdentity.PENDING_ID
    }.distinctUntilChanged()

    /**
     * Flow of the paired target's identity (used by Monitor). Only its changes (ISSUE-JAN1.0-O382): a Monitor ID edit
     * rewrites the store, and a re-emitted target restarted what follows it, the alarm book with its acknowledgements.
     */
    val targetId: Flow<String?> = dataStore.data.map { prefs ->
        prefs[targetIdKey]
    }.distinctUntilChanged()

    /**
     * Ensures a stable, hardware-bound identity is generated and persisted.
     */
    suspend fun ensureIdentityGenerated(rolePrefix: String) {
        val prefs = dataStore.data.first()
        
        if (prefs[selfIdKey] == null) {
            generate(rolePrefix)
        }
    }

    /**
     * R-ID 615: Forces regeneration of identity to factory defaults.
     */
    suspend fun resetIdentity(rolePrefix: String) {
        dataStore.edit { it.clear() }
        generate(rolePrefix)
    }

    private suspend fun generate(rolePrefix: String) {
        val salt = ForensicIdentity.generateSalt()
        val defaultId = ForensicIdentity.getDefaultId(rolePrefix)
        
        dataStore.edit { settings ->
            settings[selfIdKey] = defaultId
            settings[saltKey] = salt
        }
    }

    suspend fun setTargetId(id: String) {
        if (ForensicIdentity.isValid(id)) {
            dataStore.edit { it[targetIdKey] = id }
        }
    }

    suspend fun setSelfId(id: String) {
        if (ForensicIdentity.isValid(id)) {
            dataStore.edit { settings ->
                settings[selfIdKey] = id
            }
        }
    }

    /**
     * Follows the paired Sensor's own rename (ISSUE-JAN1.2-O386): the target becomes [toId] only while it is still
     * [fromId], in one edit, so a pairing changed meanwhile is kept. Returns whether it changed.
     */
    suspend fun followRenamedTarget(fromId: String, toId: String): Boolean {
        if (!ForensicIdentity.isValid(toId)) return false
        var changed = false
        dataStore.edit { settings ->
            if (settings[targetIdKey] == fromId) {
                settings[targetIdKey] = toId
                changed = true
            }
        }
        return changed
    }

    suspend fun clearTargetId() {
        dataStore.edit { it.remove(targetIdKey) }
    }

    companion object {
        /** The file of the app's own identity store. */
        const val FILE_NAME = "forensic_identity.preferences_pb"
    }

    /**
     * Internal singleton to ensure only one DataStore instance exists per process for each identity file.
     */
    private object DataStoreSingleton {
        private val instances = HashMap<String, DataStore<Preferences>>()

        fun getInstance(context: Context, fileName: String): DataStore<Preferences> = synchronized(this) {
            instances.getOrPut(fileName) {
                PreferenceDataStoreFactory.create(
                    produceFile = {
                        BackupStoreFile.moveIfNeeded(
                            legacy = File(context.noBackupFilesDir, fileName),
                            target = BackupStoreFile.location(context.filesDir, fileName)
                        )
                    }
                )
            }
        }
    }
}
