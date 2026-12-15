package com.jd.core.shared

import org.junit.Assert.*
import org.junit.Test

/**
 * ForensicIdentityTest: Ported from OLD codebase.
 * Validates R-ID 765: Salted Identity Generation and Format Validation.
 * Ensures strict hex-encoding and length requirements in pure Kotlin.
 */
class ForensicIdentityTest {

    @Test
    fun verifyDefaultIdentityConstants() {
        assertEquals("Default Tracker ID must be 'T'", "T", ForensicIdentity.DEFAULT_TRACKER_ID)
        assertEquals("Default Monitor ID must be 'V'", "V", ForensicIdentity.DEFAULT_MONITOR_ID)
        assertEquals("Default Tracker ID for PREFIX_SENSOR must be 'T'", "T", ForensicIdentity.getDefaultId(ForensicIdentity.PREFIX_SENSOR))
        assertEquals("Default Monitor ID for PREFIX_MONITOR must be 'V'", "V", ForensicIdentity.getDefaultId(ForensicIdentity.PREFIX_MONITOR))
    }

    /** ISSUE-DEC13.5-O237: the store's placeholder is no ID, so a new Sensor never sends under it. */
    @Test
    fun thePlaceholderIsNoValidId() {
        assertFalse(ForensicIdentity.isValid(ForensicIdentity.PENDING_ID))
        assertFalse(ForensicIdentity.isValid(" "))
        assertTrue(ForensicIdentity.isValid("T"))
        assertTrue(ForensicIdentity.isValid("T3"))
    }

    @Test
    fun verifyIdentityGenerationFormat() {
        val rawId = "device-123"
        val salt = ForensicIdentity.generateSalt()
        val identity = ForensicIdentity.create(rawId, salt)
        
        // Assert: Format must be exactly 64-character SHA-256 hex string
        assertEquals("Identity must be 64 characters", 64, identity.length)
        assertTrue("Identity must be hex encoded", identity.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' })
    }

    @Test
    fun verifyIdentitySaltUniqueness() {
        val rawId = "stable-hardware-id"
        
        val salt1 = ForensicIdentity.generateSalt()
        val salt2 = ForensicIdentity.generateSalt()
        assertNotEquals("Salts must be unique (UUID)", salt1, salt2)

        val id1 = ForensicIdentity.create(rawId, salt1)
        val id2 = ForensicIdentity.create(rawId, salt2)
        assertNotEquals("Identities with different salts must differ", id1, id2)
    }

    @Test
    fun verifyIdentityValidationLogic() {
        val singleCharId = "a"
        val shortId = "device-1"
        val nonHexId = "my_tracker_id_123!"
        val blankId = "   "
        val emptyId = ""

        assertTrue("Single-character ID must be accepted", ForensicIdentity.isValid(singleCharId))
        assertTrue("Short ID must be accepted", ForensicIdentity.isValid(shortId))
        assertTrue("Non-hex / arbitrary ID must be accepted", ForensicIdentity.isValid(nonHexId))
        assertFalse("Blank ID must be rejected", ForensicIdentity.isValid(blankId))
        assertFalse("Empty ID must be rejected", ForensicIdentity.isValid(emptyId))
    }

    /** Chapter 240 (ISSUE-NOV22.7-O135): the Monitor's own ID, set in its Setup dialog. */
    @Test
    fun monitorIdMustNotBeBlankOrTheTrackerId() {
        assertNull(ForensicIdentity.monitorIdProblem("M1", "T"))
        assertNull("Unpaired: any ID", ForensicIdentity.monitorIdProblem("T", null))
        assertEquals("The Monitor ID cannot be blank", ForensicIdentity.monitorIdProblem(" ", "T"))
        assertEquals("The Monitor ID and the Tracker ID must differ", ForensicIdentity.monitorIdProblem("T", "T"))
        assertNotNull("Spaces around an ID do not make it another", ForensicIdentity.monitorIdProblem(" T ", "T"))
        assertNull("IDs differ by case", ForensicIdentity.monitorIdProblem("t", "T"))
    }
}
