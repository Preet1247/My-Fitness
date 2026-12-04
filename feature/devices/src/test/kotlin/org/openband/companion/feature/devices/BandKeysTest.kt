package org.openband.companion.feature.devices

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BandKeysTest {
    private val vault = InMemoryBandKeyVault()
    private val keys = BandKeys(vault)
    private val good = "00112233445566778899AABBCCDDEEFF"

    @Test fun noKeyByDefault() {
        assertEquals(KeyStatus.NONE, keys.status("d1"))
        assertNull(keys.fingerprint("d1"))
    }

    @Test fun validKeyIsStoredPerDevice() {
        assertNull(keys.save("d1", good))
        assertEquals(KeyStatus.STORED, keys.status("d1"))
        assertEquals(KeyStatus.NONE, keys.status("d2"))
        assertEquals(16, vault.get("d1")!!.size)
        assertEquals(6, keys.fingerprint("d1")!!.length)
    }

    @Test fun invalidKeyIsRejectedAndNothingStored() {
        assertNotNull(keys.save("d1", "1234"))
        assertNotNull(keys.save("d1", "zz".repeat(16)))
        assertFalse(vault.has("d1"))
    }

    @Test fun fingerprintNeverContainsTheKey() {
        keys.save("d1", good)
        assertFalse(good.contains(keys.fingerprint("d1")!!, ignoreCase = true))
    }

    @Test fun removeDeletesTheKey() {
        keys.save("d1", good)
        keys.remove("d1")
        assertEquals(KeyStatus.NONE, keys.status("d1"))
    }

    @Test fun undecryptableBlobIsReportedNotHidden() {
        val broken = object : BandKeyVault by vault { override fun has(deviceId: String) = true; override fun get(deviceId: String): ByteArray? = null }
        assertEquals(KeyStatus.UNREADABLE, BandKeys(broken).status("d1"))
    }

    @Test fun storedKeyNeverClaimsAuthentication() {
        assertTrue(KeyStatus.entries.none { "authenticat" in it.label.lowercase() || "paired" in it.label.lowercase() })
    }
}
