package com.jd.app.sensor

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.jd.core.shared.LevelCondition
import com.jd.core.shared.LevelSince
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** ISSUE-DEC27.12-O349: the open level spells are kept in the Sensor's settings file for a restart. */
class LevelSpellsStoreTest {

    @get:Rule val folder = TemporaryFolder()

    private fun store() = SensorDataStore(PreferenceDataStoreFactory.create { folder.newFile("sensor.preferences_pb").also { it.delete() } })

    @Test
    fun theSpellsAreKeptAndReadBack() = runBlocking {
        val store = store()
        assertTrue("None before", store.levelSpells.first().isEmpty())
        val spells = mapOf(
            LevelCondition.POWER_OFF to LevelSince(1_000L),
            LevelCondition.HIGH_TEMPERATURE to LevelSince(2_000L, isFromStart = true)
        )
        store.saveLevelSpells(spells)
        assertEquals(spells, store.levelSpells.first())
        store.saveLevelSpells(emptyMap())
        assertTrue(store.levelSpells.first().isEmpty())
    }
}
