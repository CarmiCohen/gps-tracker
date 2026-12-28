package com.jd.app.monitor

import android.content.Context
import androidx.room.Room
import com.jd.core.network.SignalingClient
import com.jd.core.shared.EventLog
import com.jd.core.shared.EventSource
import com.jd.core.shared.GraphHistory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MonitorModule {

    @Provides
    @Singleton
    fun provideMonitorDatabase(@ApplicationContext context: Context): MonitorDatabase {
        return Room.databaseBuilder(
            context,
            MonitorDatabase::class.java,
            "monitor_db"
        )
        .addMigrations(MIGRATION_4_5)
        .fallbackToDestructiveMigration(dropAllTables = false) // A schema change without a migration rebuilds Room's own tables.
        .build()
    }

    @Provides
    fun provideTrailDao(db: MonitorDatabase): TrailDao = db.trailDao()

    /** The trails database above is credential-protected; what writes it waits for the first unlock (ISSUE-DEC27.16-O354). */
    @Provides
    @Singleton
    fun provideUserUnlock(@ApplicationContext context: Context): UserUnlock = UserUnlock.watch(context)

    @Provides
    @Singleton
    fun provideMonitorDataStore(@ApplicationContext context: Context): MonitorDataStore {
        return MonitorDataStore(context)
    }

    /**
     * The Monitor's events and the Sensor's events it received (ISSUE-NOV10.8-O84), in device-protected storage: the
     * session runs before the first unlock (ISSUE-DEC27.16-O354).
     */
    @Provides
    @Singleton
    fun provideEventLog(@ApplicationContext context: Context): EventLog =
        EventLog(File(context.createDeviceProtectedStorageContext().filesDir, EventLog.FILE_NAME), EventSource.MONITOR)

    /** The paired Sensor's samples it received and the Monitor's own, for the Graphs (ISSUE-NOV10.8-O84 part 3), as the events. */
    @Provides
    @Singleton
    fun provideMonitorGraphs(@ApplicationContext context: Context): MonitorGraphs {
        val filesDir = context.createDeviceProtectedStorageContext().filesDir
        return MonitorGraphs(
            sensor = GraphHistory(File(filesDir, GraphHistory.SENSOR_FILE_NAME)),
            own = GraphHistory(File(filesDir, GraphHistory.MONITOR_FILE_NAME))
        )
    }

    @Provides
    @Singleton
    fun provideMonitorRepository(
        trailDao: TrailDao,
        signalingClient: SignalingClient,
        dataStore: MonitorDataStore,
        unlock: UserUnlock
    ): MonitorRepository {
        return MonitorRepository(trailDao, signalingClient, dataStore, unlock)
    }
}
