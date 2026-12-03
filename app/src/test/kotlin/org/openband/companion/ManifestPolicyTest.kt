package org.openband.companion

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Static guards on the source manifests and network-security-config (privacy guarantees must not regress silently). */
class ManifestPolicyTest {
    private fun text(path: String) = File(path).readText()

    @Test fun mainManifestDisablesBackupAndCleartextAndDeclaresNoInternet() {
        val m = text("src/main/AndroidManifest.xml")
        assertTrue(m.contains("android:allowBackup=\"false\""))
        assertTrue(m.contains("android:usesCleartextTraffic=\"false\""))
        assertTrue(m.contains("android:networkSecurityConfig=\"@xml/network_security_config\""))
        assertFalse(m.contains("debuggable"))
        assertFalse(m.contains("android.permission.INTERNET"))
    }

    @Test fun onlyTheOnlineFlavorDeclaresInternet() {
        assertTrue(text("src/online/AndroidManifest.xml").contains("android.permission.INTERNET"))
    }

    @Test fun networkSecurityConfigForbidsCleartextAndUserCas() {
        val c = text("src/main/res/xml/network_security_config.xml")
        assertTrue(c.contains("<base-config cleartextTrafficPermitted=\"false\">"))
        assertFalse(c.contains("cleartextTrafficPermitted=\"true\""))
        assertFalse(c.contains("src=\"user\""))
    }

    @Test fun dataExtractionRulesExcludeEverythingFromCloudBackupAndTransfer() {
        val r = text("src/main/res/xml/data_extraction_rules.xml")
        for (domain in listOf("root", "file", "database", "sharedpref", "external")) {
            assertTrue(domain, Regex("<exclude domain=\"$domain\" />").findAll(r).count() == 2)
        }
    }
}
