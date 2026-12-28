package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ISSUE-DEC26.2-O327: a switch of the default network (Wi-Fi to LTE) is told at once, so the relay socket is renewed
 * and the Events list shows it; the first network and repeated callbacks for the same one are no change.
 */
class NetworkSwitchTest {

    private val wifi = UserTextKey.NETWORK_WIFI
    private val mobile = UserTextKey.NETWORK_MOBILE

    @Test
    fun `only a change of the default network is a change`() {
        val switch = DefaultNetworkSwitch<String, UserTextKey>()
        assertTrue(switch.isNew("w1"))
        assertNull("The first network is the socket's own", switch.onDefault("w1", wifi))
        assertFalse(switch.isNew("w1"))
        assertNull("The same network again", switch.onDefault("w1", wifi))
        assertEquals("Wi-Fi to LTE", NetworkChange(wifi, mobile), switch.onDefault("c1", mobile))
        assertNull("An old network lost after the switch", switch.onLost("w1"))
        assertEquals("The default lost", NetworkChange(mobile, null), switch.onLost("c1"))
        assertEquals("Back after the loss", NetworkChange(null, wifi), switch.onDefault("w2", wifi))
    }

    /** ISSUE-DEC28.12-O362: the Monitor's own internet state from the default-network callbacks, not a poll. */
    @Test
    fun `the internet state follows the default network only`() {
        val net = DefaultNetworkInternet<String>()
        assertFalse("Nothing known yet", net.isAvailable)
        assertTrue("Wi-Fi with internet", net.onCapabilities("w1", internet = true))
        assertFalse("Wi-Fi without internet", net.onCapabilities("w1", internet = false))
        assertTrue(net.onCapabilities("w1", internet = true))
        assertFalse("Blocked for the app", net.onBlocked("w1", blocked = true))
        assertFalse("Another network unblocked", net.onBlocked("c1", blocked = false))
        assertTrue("A new default is not blocked", net.onCapabilities("c1", internet = true))
        assertTrue("The old default lost", net.onLost("w1"))
        assertFalse("The default lost", net.onLost("c1"))
        assertFalse("Unblocking a lost network", net.onBlocked("c1", blocked = false))
    }

    @Test
    fun `the Events lines name the networks`() {
        assertEquals("Network: Wi-Fi to Mobile", networkChangeText(NetworkChange(wifi, mobile)).english())
        assertEquals("Network lost: Mobile", networkChangeText(NetworkChange(mobile, null)).english())
        assertEquals("Network back: Wi-Fi", networkChangeText(NetworkChange(null, wifi)).english())
        assertEquals(UserTextKey.NETWORK_SWITCHED.name, networkChangeText(NetworkChange(wifi, mobile)).key)
    }
}
