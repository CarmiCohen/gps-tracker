package com.jd.core.shared

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A text by key keeps its English as the event's message and travels and is stored with it (ISSUE-NOV25.22-O152). */
@OptIn(ExperimentalCoroutinesApi::class)
class UserTextTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theEnglishFillsTheArgumentsAndNestedTexts() {
        assertEquals("Trails saved: 12 points to Download/x.json", userText(UserTextKey.TRAILS_SAVED_TO, 12, "Download/x.json").english())
        assertEquals("Settings imported: Sensor none, 0 home points, 3 trail points", userText(UserTextKey.SETTINGS_IMPORTED, UserTextKey.NONE, 0, 3).english())
        assertNull("A newer phone's key", UserText("A_NEWER_PHONES_KEY").english())
    }

    /** Every key is found by its own name, an unknown name by none (ISSUE-DEC27.16-O352 (30)). */
    @Test
    fun everyKeyIsFoundByItsName() {
        for (key in UserTextKey.entries) assertEquals(key, UserTextKey.byName(key.name))
        assertNull(UserTextKey.byName("A_NEWER_PHONES_KEY"))
        assertNull(UserTextKey.byName("trails_saved_to"))
    }

    /** A settings page name keeps English in the message and its phone's language when shown; it travels with both. */
    @Test
    fun aSettingsNameIsEnglishInTheMessageAndItsPhonesLanguageWhenShown() {
        val text = SensorSetupItem.BACKGROUND_LOCATION.labelText("iw")
        assertEquals("Location 'Allow all the time'", text.english())
        assertEquals("כן, כל הזמן", text.args.single().settingShown())
        assertEquals(text, Json.decodeFromString(UserText.serializer(), Json.encodeToString(UserText.serializer(), text)))
        assertEquals("Microphone", SensorSetupItem.MICROPHONE.labelText("iw").english())
        val newer = UserTextArg(setting = "A_NEWER_PHONES_NAME", language = "iw")
        assertEquals("A_NEWER_PHONES_NAME", newer.english())
        assertEquals("A_NEWER_PHONES_NAME", newer.settingShown())
    }

    @Test
    fun aRefusedFileGivesItsProblemByKeyAndTheSameEnglishMessage() {
        val e = SettingsFileException(SettingsFileProblem.NOT_THIS_FORMAT, "GPS Monitor trails")
        assertEquals(userText(UserTextKey.FILE_NOT_THIS_FORMAT, "GPS Monitor trails"), e.userText())
        assertEquals("Not a GPS Monitor trails file", e.message)
        assertEquals(UserTextArg.of(e.userText()), e.userTextArg())
        assertEquals("Any other failure shows its own message", UserTextArg.of("disk full"), Exception("disk full").userTextArg())
        assertEquals(UserTextArg.of("IllegalStateException"), IllegalStateException().userTextArg())
    }

    @Test
    fun anEventWithAndWithoutItsTextReadsBack() {
        val json = Json { ignoreUnknownKeys = true }
        val event = EventEntry("M1", 5L, EventSource.MONITOR, EventLevel.INFO, "Trails loaded: 4 points", text = userText(UserTextKey.TRAILS_LOADED, 4))
        assertEquals(event, json.decodeFromString<EventEntry>(json.encodeToString(EventEntry.serializer(), event)))
        val without = """{"id":"M2","timestampMs":6,"source":"MONITOR","level":"INFO","message":"Relay connected"}"""
        assertNull(json.decodeFromString<EventEntry>(without).text)
    }

    @Test
    fun recordingATextKeepsItAndItsEnglishMessage() = runTest {
        val log = EventLog(folder.newFile(EventLog.FILE_NAME), EventSource.MONITOR, clock = { 1_000L }, writer = StandardTestDispatcher(testScheduler))
        log.record(EventLevel.WARNING, userText(UserTextKey.EXPORT_FAILED, userText(UserTextKey.FILE_NOT_OPENED)))
        advanceUntilIdle()
        val recorded = log.events.value.single()
        assertEquals("Export failed: The file could not be opened", recorded.message)
        assertEquals(UserTextKey.EXPORT_FAILED.name, recorded.text?.key)
    }
}
