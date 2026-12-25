package com.jd.app.sensor

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.jd.core.shared.SensorBehaviour
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * ISSUE-DEC23.20-O287: one shared detection set. The Sensor keeps the newest set a Monitor sent and sends the set in use
 * back to a Monitor that sent an older one; the same revision is never sent back.
 */
class SensorBehaviourShareBackTest {

    @get:Rule val folder = TemporaryFolder()

    private fun store() = SensorDataStore(PreferenceDataStoreFactory.create { folder.newFile("sensor.preferences_pb").also { it.delete() } })

    private suspend fun SensorDataStore.take(behaviour: SensorBehaviour) = takeSensorBehaviour(behaviour, this::saveSensorBehaviour)

    @Test
    fun aNewerSetIsStoredAndNothingIsSentBack() = runBlocking {
        val store = store()
        val newer = SensorBehaviour(noiseAlert = false, revision = 20L)

        val intake = store.take(newer)

        assertTrue(intake.stored)
        assertNull(intake.shareBack)
        assertEquals(newer, store.sensorBehaviour.first())
    }

    @Test
    fun aMonitorSendingAnOlderSetGetsTheSetInUseBack() = runBlocking {
        val store = store()
        val inUse = SensorBehaviour(tiltAlert = false, tiltSensitivity = 0.9f, revision = 30L)
        store.take(inUse)

        val intake = store.take(SensorBehaviour(tiltAlert = true, revision = 10L))

        assertFalse(intake.stored)
        assertEquals(inUse, intake.shareBack)
        assertEquals("The older set does not replace the one in use", inUse, store.sensorBehaviour.first())
    }

    @Test
    fun theSameRevisionIsNeitherStoredNorSentBack() = runBlocking {
        val store = store()
        val inUse = SensorBehaviour(lightAlert = false, revision = 30L)
        store.take(inUse)

        // A Monitor coming online sends the set it already shares: no reply, so two phones do not answer each other.
        val intake = store.take(inUse.copy())

        assertFalse(intake.stored)
        assertNull(intake.shareBack)
    }

    @Test
    fun aRevisionZeroSetOverTheDefaultsGetsNoReply() = runBlocking {
        // Nothing stored reads as the defaults at revision 0; a Monitor's revision-0 set is the same revision.
        val intake = store().take(SensorBehaviour(revision = 0L))

        assertFalse(intake.stored)
        assertNull(intake.shareBack)
    }
}
