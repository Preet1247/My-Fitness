package org.openband.companion

import kotlinx.coroutines.flow.first
import org.openband.companion.core.network.HttpUrlConnectionGateway
import org.openband.companion.core.network.NetworkGateway
import org.openband.companion.core.privacy.NetworkModeRepository
import org.openband.companion.core.privacy.PrivacyLog

/**
 * `online` flavor: owns the single [NetworkGateway]. No feature is registered yet, so the allowed
 * feature set is empty and every request is refused (and logged) whatever the selected mode.
 */
class FlavorExtras(modeRepository: NetworkModeRepository, log: PrivacyLog) {
    val internetCapable: Boolean = true

    val gateway: NetworkGateway = HttpUrlConnectionGateway(
        modeProvider = { modeRepository.mode.first() },
        allowedFeatures = emptySet(),
        log = log,
    )
}
