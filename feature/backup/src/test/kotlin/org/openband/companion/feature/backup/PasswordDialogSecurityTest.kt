package org.openband.companion.feature.backup

import androidx.compose.ui.window.SecureFlagPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class PasswordDialogSecurityTest {
    @Test fun passwordDialogWindowIsFlagSecure() {
        assertEquals(SecureFlagPolicy.SecureOn, PasswordDialogProperties.securePolicy)
    }
}
