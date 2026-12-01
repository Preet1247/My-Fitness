package org.openband.companion

import org.openband.companion.core.privacy.NetworkModeRepository
import org.openband.companion.core.privacy.PrivacyLog

/** `offline` flavor: no network code at all (this flavor does not depend on :core:network). */
@Suppress("UNUSED_PARAMETER")
class FlavorExtras(modeRepository: NetworkModeRepository, log: PrivacyLog) {
    val internetCapable: Boolean = false
}
