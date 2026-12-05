package org.openband.companion.feature.devices

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold

val TROUBLESHOOTING_STEPS: List<Pair<String, String>> = listOf(
    "The band is not busy with another phone app" to "A band that is connected to Mi Fitness usually stops advertising, so no other app can find it. Temporarily force-stop Mi Fitness (Settings → Apps → Mi Fitness → Force stop) and scan again. This does not change Mi Fitness or its data; it reconnects when you open it again.",
    "Look under \"Other Bluetooth devices\"" to "Smart Band 10 and 11 are found by their advertised name and may appear over Bluetooth Classic or Bluetooth LE. If your band shows up there under a different name, it is a model or firmware OpenBand does not recognise yet: note its exact name for a bug report.",
    "Bluetooth is on" to "Open quick settings and make sure Bluetooth is enabled. OpenBand reconnects by itself when it comes back on.",
    "Permissions are granted" to "OpenBand needs the Nearby devices permission (Android 12 and newer) or Location (Android 11 and older, with location services on). Check Diagnostics.",
    "No other band app is using it" to "A band talks to one app at once. Close Mi Fitness and any other band app such as Gadgetbridge (swipe them away from recent apps) before connecting from OpenBand. OpenBand never changes those apps.",
    "The band is close and awake" to "Stay within 1 to 2 metres and raise your wrist so the band screen is on. Thick walls or a phone in a pocket on the far side of the body weaken the signal.",
    "Restart Bluetooth" to "Switch Bluetooth off, wait five seconds, switch it on. This clears Android's stale connection state, which is the usual fix for error 133.",
    "Forget and add the band again" to "Open the device, choose Forget this device, then use Add device. This removes only OpenBand's saved profile, never the band or other apps.",
)

val PAIRING_STEPS: List<Pair<String, String>> = listOf(
    "Charge the band" to "Make sure it has more than 20% battery so it does not switch off while pairing.",
    "Close Mi Fitness" to "If your band is set up in Mi Fitness, close that app. Do not uninstall or reset anything in it.",
    "Turn on Bluetooth" to "OpenBand asks for permission the first time it scans. On Android 12 and newer this is Nearby devices only; no location is used.",
    "Open Add device and scan" to "Hold the band within arm's reach with its screen on. Bands appear with a signal strength indicator.",
    "Choose your band" to "Tap Add on your band. Only the last four characters of its address are shown in the app. You can also use the system picker if your phone offers it.",
    "Connect from the device screen" to "Tap Connect. Today OpenBand reaches the connected, read-only state and reads the battery level if the band offers it; authentication is not supported yet, so no health data is transferred.",
)

@Composable
fun TroubleshootingScreen(onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    OBScaffold(title = "Troubleshooting", onBack = onBack, modifier = modifier) {
        Text("Work through these in order and try Connect again after each one.", style = MaterialTheme.typography.bodyMedium)
        OBCard(Modifier.fillMaxWidth()) { NumberedSteps(TROUBLESHOOTING_STEPS) }
    }
}

@Composable
fun PairingInstructionsScreen(onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    OBScaffold(title = "Pairing instructions", onBack = onBack, modifier = modifier) {
        InfoBanner(
            "Pre-alpha: pairing here only saves the band on this phone. Authenticating with the band is not supported yet.",
            Icons.Rounded.Info, MaterialTheme.colorScheme.primary,
        )
        OBCard(Modifier.fillMaxWidth()) { NumberedSteps(PAIRING_STEPS) }
    }
}
