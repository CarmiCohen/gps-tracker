package com.jd.core.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Chapter 167 (ISSUE-NOV8.101-O59, ISSUE-NOV8.13-O56 / Version Nov9.5-DefaultId): which ID each app connects with.
 *
 * The Monitor started at boot never opens its first screen, so it creates its default ID (`V`) itself before it
 * connects; otherwise it would join the relay as `PENDING_IDENTITY`. The ID is created only when none is stored, so
 * an assigned ID is kept.
 *
 * A new Sensor instead connects only once its user chose an ID on its first screen (or imported a settings file), so
 * a second Sensor never joins as the first one's `T` (ISSUE-DEC13.5-O237).
 */
class IdentityAtConnectTest {

    private fun read(path: String) = File("../$path").readText(Charsets.UTF_8)

    @Test
    fun monitorCreatesItsIdBeforeConnecting() {
        val path = "app-monitor/src/main/kotlin/com/jd/app/monitor/MonitorSessionService.kt"
        val source = read(path)
        val ensure = source.indexOf("ensureIdentityGenerated(ForensicIdentity.PREFIX_MONITOR)")
        val firstRead = source.indexOf("identityManager.selfId")
        assertTrue(ensure >= 0, "$path must create its ID before connecting")
        assertTrue(firstRead > ensure, "$path must create its ID before it reads selfId")
    }

    @Test
    fun sensorConnectsOnlyWithAChosenId() {
        val service = read("app-sensor/src/main/kotlin/com/jd/app/sensor/SensorService.kt")
        val admin = read("app-sensor/src/main/kotlin/com/jd/app/sensor/AdminActivity.kt")
        assertFalse(service.contains("ensureIdentityGenerated"), "the Sensor service must not give itself the default ID")
        assertFalse(admin.contains("ensureIdentityGenerated"), "the Sensor's screen must not give it the default ID unasked")
        val joined = service.indexOf("relayTargets(identityManager.selfId,")
        val connect = service.indexOf("signalingClient.connect(")
        assertTrue(joined >= 0 && connect > joined, "the Sensor must connect only through relayTargets")
        assertTrue(service.contains("combine(selfIds.filter(ForensicIdentity::isValid)"), "relayTargets must pass a set ID only")
        assertTrue(admin.contains("trackerId == ForensicIdentity.PENDING_ID"), "a Sensor without an ID must show its first screen")
    }

    @Test
    fun anAssignedIdIsKept() {
        val manager = read("core-network/src/main/kotlin/com/jd/core/network/ForensicIdentityManager.kt")
        assertTrue(Regex("""if \(prefs\[selfIdKey] == null\)\s*\{\s*generate\(""").containsMatchIn(manager), "the default ID must be written only when no ID is stored")
        assertEquals("T", ForensicIdentity.getDefaultId(ForensicIdentity.PREFIX_SENSOR))
    }
}
