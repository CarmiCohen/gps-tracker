package com.jd.app.monitor

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ISSUE-DEC27.16-O354: what needs the credential-protected trails waits for the phone's first unlock. */
class UserUnlockTest {

    @Test
    fun anUnlockedPhoneDoesNotWait() = runTest {
        val unlock = UserUnlock.unlocked()
        unlock.awaitUnlocked()
        assertTrue(unlock.isUnlocked)
    }

    @Test
    fun aLockedPhoneWaitsUntilTheUnlock() = runTest {
        val unlock = UserUnlock(unlockedAtStart = false)
        val waiting = async { unlock.awaitUnlocked() }
        runCurrent()
        assertFalse("Still waiting before the unlock", waiting.isCompleted)

        unlock.markUnlocked()
        runCurrent()
        assertTrue("Done at the unlock", waiting.isCompleted)
        assertTrue(unlock.isUnlocked)
    }

    @Test
    fun aSecondUnlockChangesNothing() = runTest {
        val unlock = UserUnlock(unlockedAtStart = false)
        unlock.markUnlocked()
        unlock.markUnlocked()
        unlock.awaitUnlocked()
        assertTrue(unlock.isUnlocked)
    }
}
