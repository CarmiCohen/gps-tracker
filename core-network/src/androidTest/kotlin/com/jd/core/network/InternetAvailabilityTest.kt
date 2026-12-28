package com.jd.core.network

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** ISSUE-DEC28.12-O362: the internet state comes from the registered default-network callback, not a poll. */
@RunWith(AndroidJUnit4::class)
class InternetAvailabilityTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun hasInternetNow(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        return caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    @Test
    fun theFirstValueIsTheInitialRead() = runBlocking {
        assertEquals(true, internetAvailableFlow(context) { true }.first())
    }

    @Test
    fun theCallbackCorrectsAWrongInitialRead() = runBlocking {
        assumeTrue("Needs a phone online", hasInternetNow())
        val corrected = withTimeout(5_000) { internetAvailableFlow(context) { false }.first { it } }
        assertEquals(true, corrected)
    }
}
