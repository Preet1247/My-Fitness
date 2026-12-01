package org.openband.companion.core.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PrivacyLogTest {
    @Test fun ringKeepsNewestEntries() {
        var t = 0L
        val log = PrivacyLog(capacity = 3, clock = { ++t })
        repeat(5) { log.record(PrivacyEventKind.NETWORK, "f$it", "host", allowed = false) }
        assertEquals(listOf("f2", "f3", "f4"), log.entries.value.map { it.feature })
        assertEquals(listOf(3L, 4L, 5L), log.entries.value.map { it.timestampMs })
    }

    @Test fun defaultStatusIsOfflineAndAccountFree() {
        val s = PrivacyStatus()
        assertEquals(NetworkMode.OFFLINE, s.internetMode)
        assertFalse(s.internetCapableBuild)
        assertEquals(listOf("None", "None", "None", "None"), listOf(s.accountDependency, s.ads, s.analytics, s.telemetry))
    }
}
