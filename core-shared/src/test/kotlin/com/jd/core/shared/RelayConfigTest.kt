package com.jd.core.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Verifies Chapter 119.1: both apps share one default relay and honor a saved URL. */
class RelayConfigTest {

    @Test
    fun defaultIsTheLiveRelay() {
        assertEquals("https://gps-survival-relay.onrender.com", RelayConfig.DEFAULT_URL)
    }

    @Test
    fun missingOrBlankSavedUrlUsesTheDefault() {
        assertEquals(RelayConfig.DEFAULT_URL, RelayConfig.resolve(null))
        assertEquals(RelayConfig.DEFAULT_URL, RelayConfig.resolve(""))
        assertEquals(RelayConfig.DEFAULT_URL, RelayConfig.resolve("   "))
    }

    @Test
    fun malformedUrlsAreRejected() {
        listOf("not a url", "htp:/bad", "ftp://relay.example.com", "http://", "gps-survival-relay.onrender.com")
            .forEach { assertFalse(it, RelayConfig.isValid(it)) }
    }

    @Test
    fun encryptedSchemesAreAccepted() {
        listOf("https://relay.example.com", "wss://relay.example.com", "HTTPS://relay.example.com:8443")
            .forEach { assertTrue(it, RelayConfig.isValid(it)) }
    }

    /** ISSUE-DEC27.16-O352 (29): a cleartext relay URL would send rows in clear. */
    @Test
    fun cleartextSchemesAreRejected() {
        listOf("http://10.0.0.2:3000", "ws://relay.example.com", "HTTP://relay.example.com")
            .forEach { assertFalse(it, RelayConfig.isValid(it)) }
    }

    @Test
    fun aSavedCleartextUrlFallsBackToTheDefault() {
        assertEquals(RelayConfig.DEFAULT_URL, RelayConfig.resolve("http://127.0.0.1:3000"))
        assertEquals(RelayConfig.DEFAULT_URL, RelayConfig.resolve("ws://relay.example.com"))
    }

    @Test
    fun malformedSavedUrlFallsBackToTheDefault() {
        assertEquals(RelayConfig.DEFAULT_URL, RelayConfig.resolve("not a url"))
    }

    @Test
    fun savedUrlIsKept() {
        assertEquals("wss://127.0.0.1:3000", RelayConfig.resolve(" wss://127.0.0.1:3000 "))
    }
}
