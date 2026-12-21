package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** ISSUE-DEC15.4-O243: the install token that tells two Sensor phones under one ID apart, and their warning. */
class DuplicateSensorTest {

    @get:Rule val folder = TemporaryFolder()

    @Test
    fun tokenIsCreatedOnceAndKept() {
        val file = File(folder.root, "no_backup/${InstallToken.FILE_NAME}")
        val first = InstallToken.readOrCreate(file)
        assertTrue(first.isNotBlank())
        assertEquals("A reconnect or restart sends the same token", first, InstallToken.readOrCreate(file))
    }

    @Test
    fun anotherInstallGetsAnotherToken() {
        val a = InstallToken.readOrCreate(File(folder.newFolder("a"), InstallToken.FILE_NAME))
        val b = InstallToken.readOrCreate(File(folder.newFolder("b"), InstallToken.FILE_NAME))
        assertNotEquals(a, b)
    }

    @Test
    fun anEmptyFileGetsANewToken() {
        val file = folder.newFile(InstallToken.FILE_NAME)
        val token = InstallToken.readOrCreate(file)
        assertTrue(token.isNotBlank())
        assertEquals(token, file.readText())
    }

    @Test
    fun warningNamesTheIdAndTheCount() {
        val message = duplicateSensorText(DuplicateSensorNotice("T", 2)).message()
        assertTrue(message, message.startsWith("2 phones are connected as the Sensor 'T'"))
        assertTrue(message, message.contains("Manual Device ID Setup"))
    }

    private fun n(id: String, phones: Int) = DuplicateSensorNotice(id, phones)

    @Test
    fun aDuplicateRaisesOnceAndARepeatIsSilent() {
        assertEquals(DuplicateSensorChange.Raised(n("T", 2)), duplicateSensorChange(null, n("T", 2)))
        assertEquals("the count sent again at a rejoin", DuplicateSensorChange.None, duplicateSensorChange(n("T", 2), n("T", 2)))
        assertEquals(DuplicateSensorChange.Changed(n("T", 3)), duplicateSensorChange(n("T", 2), n("T", 3)))
    }

    @Test
    fun oneOrNoPhoneClearsAndIsSilentWhenNothingIsShown() {
        assertEquals(DuplicateSensorChange.Cleared("T"), duplicateSensorChange(n("T", 2), n("T", 1)))
        assertEquals(DuplicateSensorChange.Cleared("T"), duplicateSensorChange(n("T", 2), n("T", 0)))
        assertEquals(DuplicateSensorChange.None, duplicateSensorChange(null, n("T", 1)))
    }

    @Test
    fun anotherIdReplacesTheShownWarning() {
        // The Sensor took another ID, or the Monitor follows another Sensor: the old warning is stale.
        assertEquals(DuplicateSensorChange.Cleared("T"), duplicateSensorChange(n("T", 2), n("X", 1)))
        assertEquals(DuplicateSensorChange.Raised(n("X", 2)), duplicateSensorChange(n("T", 2), n("X", 2)))
    }

    @Test
    fun shownAfterFollowsTheChange() {
        val shown = n("T", 2)
        assertEquals(n("T", 3), DuplicateSensorChange.Changed(n("T", 3)).shownAfter(shown))
        assertEquals(null, DuplicateSensorChange.Cleared("T").shownAfter(shown))
        assertEquals(shown, DuplicateSensorChange.None.shownAfter(shown))
        assertTrue(duplicateSensorClearedText("T").message().contains("'T'"))
    }

    @Test
    fun stateKeepsTheShownWarningForTheBanner() {
        val state = DuplicateSensorState()
        assertEquals(DuplicateSensorChange.None, state.apply(n("T", 1)))
        assertEquals(null, state.shown.value)
        assertEquals(DuplicateSensorChange.Raised(n("T", 2)), state.apply(n("T", 2)))
        assertEquals(DuplicateSensorChange.None, state.apply(n("T", 2)))
        assertEquals(n("T", 2), state.shown.value)
        assertEquals(DuplicateSensorChange.Cleared("T"), state.apply(n("T", 1)))
        assertEquals(null, state.shown.value)
    }
}
