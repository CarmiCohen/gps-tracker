package com.jd.app.monitor

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** ISSUE-DEC6.4-O209: the database upgrade to version 5 keeps the stored trails and adds the outside-home verdict. */
@RunWith(AndroidJUnit4::class)
class TrailMigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "trail_migration_test_db"

    @Before
    fun createVersion4() {
        context.deleteDatabase(name)
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null)
        // The version 4 table as Room made it (read from the A15's monitor_db).
        db.execSQL(
            "CREATE TABLE `trails` (`trackerId` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `sequenceId` INTEGER NOT NULL, " +
                "`lat` REAL NOT NULL, `lng` REAL NOT NULL, `accuracy` REAL NOT NULL, `status` TEXT NOT NULL, " +
                "`isLocalUser` INTEGER NOT NULL, PRIMARY KEY(`trackerId`, `timestamp`, `sequenceId`))"
        )
        db.execSQL("CREATE UNIQUE INDEX `index_trails_trackerId_sequenceId` ON `trails` (`trackerId`, `sequenceId`)")
        db.execSQL("INSERT INTO trails VALUES ('T', 1000, 1, 32.65, 35.30, 5.0, 'GEOFENCE_BREACH', 0)")
        db.version = 4
        db.close()
    }

    @After
    fun delete() {
        context.deleteDatabase(name)
    }

    @Test
    fun theUpgradeKeepsTheRowsAndStoresTheVerdict() = runBlocking {
        // No destructive fallback here: a missing or wrong migration fails the test instead of wiping the rows.
        val db = Room.databaseBuilder(context, MonitorDatabase::class.java, name).addMigrations(MIGRATION_4_5).build()
        try {
            val dao = db.trailDao()
            assertEquals(listOf(TrailEntity("T", 1000L, 1L, 32.65, 35.30, 5f, "GEOFENCE_BREACH")), dao.getAll())

            dao.insert(TrailEntity("T", 2000L, 2L, 32.66, 35.30, 5f, "VALID", isOutsideHome = true))
            assertEquals(listOf(null, true), dao.getAllRows("T").sortedBy { it.sequenceId }.map { it.isOutsideHome })
        } finally {
            db.close()
        }
    }
}
