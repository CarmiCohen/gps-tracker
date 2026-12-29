package com.jd.core.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ISSUE-DEC27.16-O352 (27): the wire tests run on Android's own org.json (through Robolectric),
 * not on a desktop copy whose `opt*`, `null` and key-order rules differ from the phone's.
 */
@RunWith(RobolectricTestRunner::class)
class AndroidJsonTest {

    @Test
    fun keysKeepTheirInsertionOrderAsOnThePhone() {
        // Android keeps a LinkedHashMap; the desktop library a HashMap.
        val json = JSONObject().put("zeta", 1).put("alpha", 2).put("mid", 3)
        assertEquals("""{"zeta":1,"alpha":2,"mid":3}""", json.toString())
    }

    @Test
    fun optStringOfANullValueReadsAsTheTextNull() {
        // Android's optString turns JSONObject.NULL into "null"; desktop org.json 2023 returns the fallback.
        assertEquals("null", JSONObject("""{"a":null}""").optString("a", "fallback"))
    }
}
