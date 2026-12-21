package com.jd.core.ui

import com.jd.core.shared.EventEntry
import com.jd.core.shared.EventLevel
import com.jd.core.shared.EventSource
import com.jd.core.shared.MotionLabel
import com.jd.core.shared.SeatSpanEvent
import com.jd.core.shared.SeatTeachEvent
import com.jd.core.shared.SensorFault
import com.jd.core.shared.SensorSetupItem
import com.jd.core.shared.TaughtExample
import com.jd.core.shared.UserText
import com.jd.core.shared.UserTextArg
import com.jd.core.shared.UserTextKey
import com.jd.core.shared.userText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The texts by key come from strings.xml, in English word for word the events' messages (ISSUE-NOV25.22-O152). */
class UserTextsTest {

    private val texts = StringsXmlTexts(listOf(R.string::class.java), listOf("core-ui"))

    private fun argumentCount(key: UserTextKey) = Regex("%(\\d+)\\$").findAll(key.english).maxOfOrNull { it.groupValues[1].toInt() } ?: 0

    @Test
    fun everyKeysStringsXmlEnglishIsItsOwn() {
        for (key in UserTextKey.entries) {
            val text = UserText(key.name, (1..argumentCount(key)).map { UserTextArg.of("a$it") })
            assertEquals(key.name, text.english(), text.shown(texts))
        }
    }

    @Test
    fun aNestedTextIsTranslatedInItsTurn() {
        val imported = userText(UserTextKey.SETTINGS_IMPORTED, UserTextKey.NONE, 2, 30)
        assertEquals("Settings imported: tracker none, 2 home points, 30 trail points", imported.shown(texts))
        val failed = userText(UserTextKey.IMPORT_FAILED, userText(UserTextKey.FILE_NOT_THIS_FORMAT, "GPS Monitor settings"))
        assertEquals("Import failed: Not a GPS Monitor settings file", failed.shown(texts))
    }

    @Test
    fun theSensorsSeatAnswersShowFromStringsXml() {
        val taught = TaughtExample(1L, MotionLabel.SIT, 1_400L, 1_000L, 3_100L, true, MotionLabel.KNOCK, emptyList())
        val withSuffixes = SeatTeachEvent.text(taught, true)
        assertEquals("Taught: sit, movement 2.1 s, starting 0.4 s before the tap; decoder: knock; seat set occupied", withSuffixes.shown(texts))
        val missed = SeatTeachEvent.text(taught.copy(found = false), null)
        assertEquals(missed.english(), missed.shown(texts))
        val rejected = userText(
            UserTextKey.TAUGHT_AGREEMENT_MISSED, 1, 3,
            UserTextArg.list(listOf(UserTextArg.of(UserTextKey.LABEL_SIT), UserTextArg.of(UserTextKey.LABEL_STAND_UP)))
        )
        assertEquals("taught examples decoded as taught 1/3 (not: sit, stand up)", rejected.shown(texts))
        for (label in MotionLabel.entries) assertEquals(SeatSpanEvent.labelText(label), UserText(SeatSpanEvent.labelKey(label)).shown(texts))
    }

    @Test
    fun theSensorsEventsShowFromStringsXml() {
        val setup = userText(
            UserTextKey.SETUP_NEEDS_ATTENTION,
            UserTextArg.clauses(listOf(userText(UserTextKey.SETUP_ITEM_MISSING, UserTextKey.SETUP_ITEM_MICROPHONE), UserText(UserTextKey.FAULT_NO_LIGHT_SENSOR)))
        )
        assertEquals("Phone setup needs attention: Microphone missing; The Sensor phone has no light sensor", setup.shown(texts))
        val traffic = userText(UserTextKey.RELAY_TRAFFIC_MONTH, "95 MB", "100 MB", 95)
        assertEquals("Relay traffic this month: 95 MB of 100 MB (95%)", traffic.shown(texts))
        val inhibited = userText(UserTextKey.INHIBITED_ON_MONITOR, userText(UserTextKey.TILT_ALERT, "18°"))
        assertEquals("Tilt alert: 18° (inhibited on the Monitor)", inhibited.shown(texts))
        for (item in SensorSetupItem.entries) assertEquals(item.label, item.labelText("en").shown(texts))
        // ISSUE-NOV25.22-O152: the page name in the Sensor phone's language, inside the text of this phone's.
        assertEquals("Battery 'לא מוגבל'", SensorSetupItem.BATTERY_UNRESTRICTED.labelText("iw").shown(texts))
        for (fault in SensorFault.entries) assertEquals(fault.text, UserText(fault.textKey).shown(texts))
    }

    @Test
    fun anEventShowsItsTextByKeyElseItsMessage() {
        val event = EventEntry("M1", 1L, EventSource.MONITOR, EventLevel.INFO, "Trails saved: 5 points")
        assertEquals("Trails saved: 5 points", event.shownText(texts))
        assertEquals("Trails saved: 7 points", event.copy(text = userText(UserTextKey.TRAILS_SAVED, 7)).shownText(texts))
        val newer = event.copy(text = UserText("A_NEWER_PHONES_KEY", listOf(UserTextArg.of(1))))
        assertNull(newer.text!!.shown(texts))
        assertEquals("A key this version does not know shows the English message", "Trails saved: 5 points", newer.shownText(texts))
    }
}
