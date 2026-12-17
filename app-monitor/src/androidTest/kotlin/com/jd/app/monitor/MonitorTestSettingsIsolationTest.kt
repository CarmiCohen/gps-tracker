package com.jd.app.monitor

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/**
 * ISSUE-DEC17.4-O250: the device tests keep their settings in their own file. The installed Monitor's trail marks made
 * the backfill tests fail on a Monitor that followed `T`, and the tests cleared those marks in the user's settings.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class MonitorTestSettingsIsolationTest {

    @get:Rule
    var hiltRule = HiltAndroidRule(this)

    @Inject lateinit var dataStore: MonitorDataStore

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() = hiltRule.inject()

    @Test
    fun theInstalledMonitorsSettingsAreNotTouched() = runBlocking {
        val installed = context.monitorDataStore.data.first()

        dataStore.saveTrailThinned(TrailThinned("T", 123L))
        dataStore.saveTrailClear(TrailClear("T", 456L))

        assertEquals(TrailThinned("T", 123L), dataStore.trailThinned.first())
        assertEquals(installed, context.monitorDataStore.data.first())
    }

    @Test
    fun aNewTestStoreStartsEmptyWithTheSirenOff() = runBlocking {
        dataStore.saveTrailThinned(TrailThinned("T", 123L))
        dataStore.saveTrailClear(TrailClear("T", 456L))

        val next = testMonitorDataStore(context)

        assertNull(next.trailThinned.first())
        assertNull(next.trailClear.first())
        assertNull(next.pacedSpans.first())
        assertTrue("A run never sounds the siren", next.alertSettings.first().globalMute)
    }
}
