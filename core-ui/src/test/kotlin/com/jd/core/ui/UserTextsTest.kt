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
import org.junit.Assert.assertFalse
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
        assertEquals("Settings imported: Sensor none, 2 home points, 30 trail points", imported.shown(texts))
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

    private val hebrew = StringsXmlTexts(listOf(R.string::class.java), listOf("core-ui"), "values-iw")

    /** ISSUE-DEC23.2-O272: the detectors' measurement lines and the seat decoder's say, once English inside the texts. */
    private val measurementKeys = listOf(
        UserTextKey.TILT_DETAIL, UserTextKey.SEATED_REST_OFF_POSITION, UserTextKey.SEATED_REST_LEARNED, UserTextKey.SEATED_REST_FIXED,
        UserTextKey.LIFT_DETAIL_ACCELEROMETER, UserTextKey.LIFT_DETAIL_BAROMETER, UserTextKey.VIBRATION_DETAIL,
        UserTextKey.VIBRATION_DETAIL_SEATED, UserTextKey.SIT_FIRST_MOVE_DOWN, UserTextKey.SIT_FIRST_MOVE_UP, UserTextKey.SIT_JOLT,
        UserTextKey.SIT_TILT, UserTextKey.SIT_BAROMETER_DROP, UserTextKey.SIT_BAROMETER_RISE, UserTextKey.SEAT_SIT_WAITS,
        UserTextKey.SEAT_SIT_IN_PERIOD, UserTextKey.SEAT_DECODER_SIT, UserTextKey.SEAT_DECODER_STATE_UNKNOWN,
        UserTextKey.SEAT_DECODER_STOPPED, UserTextKey.SEAT_DECODER_AGREES, UserTextKey.SEAT_DECODER_LATE,
        UserTextKey.SEAT_DECODER_FOUND_SIT, UserTextKey.SEAT_DECODER_UNKNOWN_MOVEMENT, UserTextKey.SEAT_SENT_EARLY,
        UserTextKey.SEAT_NOT_ALARMED, UserTextKey.TEACH_ALERT_NOT_SENT, UserTextKey.TRAIL_ARCHIVE_FAILED,
        UserTextKey.TEST_SIREN_QUIET_FOR, UserTextKey.TEST_SIREN_QUIET_ENDED
    )

    @Test
    fun theMeasurementLinesAreWholeInHebrew() {
        for (key in measurementKeys) {
            val text = UserText(key.name, (1..argumentCount(key)).map { UserTextArg.of(it) })
            val shown = text.shown(hebrew)!!
            assertFalse("$key: $shown", Regex("[A-Za-z]{2,}").containsMatchIn(shown))
        }
    }

    @Test
    fun aSensorAlertWithItsMeasurementShowsFromStringsXml() {
        val tilt = userText(UserTextKey.TILT_ALERT, UserTextArg.of(userText(UserTextKey.TILT_DETAIL, 32, 25)))
        assertEquals("Tilt alert: tilted 32 deg (limit 25 deg)", tilt.shown(texts))
        assertEquals("התראת הטיה: הוטה 32 מעלות (סף 25 מעלות)", tilt.shown(hebrew))
        val sit = UserTextArg.list(listOf(userText(UserTextKey.SIT_JOLT, "0.31"), userText(UserTextKey.SIT_TILT, "2.0")).map(UserTextArg::of))
        val dropped = userText(UserTextKey.SEAT_NOT_ALARMED, UserTextKey.LABEL_KNOCK, sit)
        assertEquals("Sit not alarmed: the seat decoder found knock: jolt 0.31 g, tilt 2.0 deg", dropped.shown(texts))
        assertEquals(dropped.english(), dropped.shown(texts))
        assertFalse(dropped.shown(hebrew)!!, Regex("[A-Za-z]{2,}").containsMatchIn(dropped.shown(hebrew)!!))
        val teaching = userText(UserTextKey.TEACH_ALERT_NOT_SENT, UserTextKey.EVIDENCE_VIBRATION, "x")
        assertEquals("לימוד המושב: התראת רטט לא נשלחה: x", teaching.shown(hebrew))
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
