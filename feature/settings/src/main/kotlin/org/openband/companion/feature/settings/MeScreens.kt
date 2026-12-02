package org.openband.companion.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.openband.companion.core.database.Sex
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.designsystem.GroupDivider
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.ScreenPadding
import org.openband.companion.core.designsystem.SegmentedTabs
import org.openband.companion.core.designsystem.SettingsGroup
import org.openband.companion.core.designsystem.SettingsRow
import org.openband.companion.core.designsystem.health

/** Me tab: profile card, goals, units and the privacy/data/about sections. */
@Composable
fun MeScreen(
    profile: UserProfile,
    demoActive: Boolean,
    onEditProfile: () -> Unit,
    onEditGoals: () -> Unit,
    onUnits: (UnitSystem) -> Unit,
    onPrivacy: () -> Unit,
    onBackup: () -> Unit,
    onData: () -> Unit,
    onDemo: () -> Unit,
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Me", style = MaterialTheme.typography.headlineSmall)
        OBCard(Modifier.fillMaxWidth(), onClick = onEditProfile) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Text(profile.nickname.take(1).uppercase().ifEmpty { "?" }, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
                }
                Column(Modifier.padding(start = 16.dp).weight(1f)) {
                    Text(profile.nickname.ifBlank { "Set up your profile" }, style = MaterialTheme.typography.titleLarge)
                    Text(profileSummary(profile), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.health.success)
                        Text("Stored only on this phone", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.health.success)
                    }
                }
            }
        }
        if (demoActive) InfoBanner("Demo data is loaded. Remove it under Developer / Demo data.", Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary)

        SettingsGroup(header = "Goals") {
            SettingsRow("Steps", subtitle = "${profile.stepGoal} per day", icon = Icons.AutoMirrored.Rounded.DirectionsWalk, iconColor = MaterialTheme.health.steps, onClick = onEditGoals)
            GroupDivider()
            SettingsRow("Calories", subtitle = "${profile.calorieGoal} kcal per day", icon = Icons.Rounded.LocalFireDepartment, iconColor = MaterialTheme.health.calories, onClick = onEditGoals)
            GroupDivider()
            SettingsRow("Sleep", subtitle = "${profile.sleepGoalMinutes / 60}h ${profile.sleepGoalMinutes % 60}m per night", icon = Icons.Rounded.Bedtime, iconColor = MaterialTheme.health.sleep, onClick = onEditGoals)
        }
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Straighten, MaterialTheme.colorScheme.primary)
                Text("Units", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
            }
            SegmentedTabs(listOf("Metric (km, kg)", "Imperial (mi, lb)"), profile.units.ordinal, { onUnits(UnitSystem.entries[it]) }, Modifier.padding(top = 14.dp))
        }
        SettingsGroup(header = "Privacy and data") {
            SettingsRow("Privacy dashboard", subtitle = "What this app can and cannot do", icon = Icons.Rounded.Shield, onClick = onPrivacy)
            GroupDivider()
            SettingsRow("Backup & restore", subtitle = "Encrypted, local, never uploaded", icon = Icons.Rounded.Backup, onClick = onBackup)
            GroupDivider()
            SettingsRow("Data export & delete", subtitle = "JSON, CSV or erase everything", icon = Icons.Rounded.Storage, onClick = onData)
        }
        SettingsGroup(header = "More") {
            SettingsRow("Developer / Demo data", subtitle = "Synthetic data to explore the app", icon = Icons.Rounded.Code, onClick = onDemo)
            GroupDivider()
            SettingsRow("About", subtitle = "No account · No ads · No tracking", icon = Icons.Rounded.Info, onClick = onAbout)
        }
    }
    }
}

private fun profileSummary(p: UserProfile): String {
    val h = if (p.units == UnitSystem.METRIC) "${p.heightCm} cm" else "${(p.heightCm / 2.54).toInt() / 12}′ ${(p.heightCm / 2.54).toInt() % 12}″"
    val w = if (p.units == UnitSystem.METRIC) "${p.weightKg} kg" else "${(p.weightKg * 2.20462).toInt()} lb"
    val sex = when (p.sex) { Sex.FEMALE -> "Female"; Sex.MALE -> "Male"; Sex.UNSPECIFIED -> null }
    return listOfNotNull(h, w, "${p.age} y", sex).joinToString(" · ")
}

@Composable
private fun StepperRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
        FilledTonalIconButton(onClick = onMinus) { Icon(Icons.Rounded.Remove, "Decrease $label") }
        Box(Modifier.size(8.dp))
        FilledTonalIconButton(onClick = onPlus) { Icon(Icons.Rounded.Add, "Increase $label") }
    }
}

/** Nickname, body data (for calorie estimates) and sex. Local only. */
@Composable
fun ProfileEditScreen(profile: UserProfile, onChange: (UserProfile.() -> UserProfile) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold("Profile", onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = profile.nickname, onValueChange = { v -> onChange { copy(nickname = v) } },
                label = { Text("Nickname") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(),
            )
            StepperRow("Height", "${profile.heightCm} cm", { onChange { copy(heightCm = heightCm - 1) } }, { onChange { copy(heightCm = heightCm + 1) } })
            StepperRow("Weight", "${profile.weightKg} kg", { onChange { copy(weightKg = weightKg - 1) } }, { onChange { copy(weightKg = weightKg + 1) } })
            StepperRow("Age", "${profile.age} years", { onChange { copy(age = age - 1) } }, { onChange { copy(age = age + 1) } })
            Text("Sex (used for calorie estimates)", Modifier.padding(top = 8.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SegmentedTabs(listOf("Not set", "Female", "Male"), profile.sex.ordinal, { onChange { copy(sex = Sex.entries[it]) } })
        }
        Text(
            "These values never leave your phone. They are only used to estimate calories, distance and heart-rate zones.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun GoalsScreen(profile: UserProfile, onChange: (UserProfile.() -> UserProfile) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold("Goals", onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            StepperRow("Steps per day", "${profile.stepGoal}", { onChange { copy(stepGoal = stepGoal - 500) } }, { onChange { copy(stepGoal = stepGoal + 500) } })
            GroupDivider()
            StepperRow("Calories per day", "${profile.calorieGoal} kcal", { onChange { copy(calorieGoal = calorieGoal - 50) } }, { onChange { copy(calorieGoal = calorieGoal + 50) } })
            GroupDivider()
            StepperRow("Active minutes", "${profile.activeMinutesGoal} min", { onChange { copy(activeMinutesGoal = activeMinutesGoal - 5) } }, { onChange { copy(activeMinutesGoal = activeMinutesGoal + 5) } })
            GroupDivider()
            StepperRow("Sleep per night", "${profile.sleepGoalMinutes / 60}h ${profile.sleepGoalMinutes % 60}m", { onChange { copy(sleepGoalMinutes = sleepGoalMinutes - 15) } }, { onChange { copy(sleepGoalMinutes = sleepGoalMinutes + 15) } })
        }
    }
}

/** Load / remove clearly marked synthetic data. */
@Composable
fun DemoDataScreen(hasDemo: Boolean, busy: Boolean, message: String?, onLoad: () -> Unit, onRemove: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold("Developer / Demo data", onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary, size = 44.dp)
                Text(if (hasDemo) "Demo data is loaded" else "No demo data", Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "Creates 30 days of synthetic steps, heart rate, SpO2, stress, sleep and about ten workouts so you can explore every screen. " +
                    "Every demo row is flagged in the database, and “Remove demo data” deletes only those rows.",
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onLoad, enabled = !busy, modifier = Modifier.padding(top = 16.dp).fillMaxWidth()) {
                Icon(Icons.Rounded.Science, null, Modifier.size(18.dp)); Text(if (hasDemo) "Reload demo data (30 days)" else "Load demo data (30 days)", Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = onRemove, enabled = !busy && hasDemo, modifier = Modifier.padding(top = 8.dp).fillMaxWidth()) {
                Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(18.dp)); Text("Remove demo data", Modifier.padding(start = 8.dp))
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
fun AboutScreen(versionName: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold("About", onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, size = 64.dp)
                Text("OpenBand", style = MaterialTheme.typography.headlineSmall)
                Text("Version $versionName", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("No account · No ads · No tracking", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
                Text(
                    "An independent, privacy-first companion for fitness bands. Pre-alpha: it does not talk to a band yet and is not affiliated with any band maker.",
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SettingsGroup(header = "Open-source licences") {
            listOf(
                "AndroidX, Jetpack Compose, Material 3 — Apache 2.0",
                "Material Symbols icons — Apache 2.0",
                "Kotlin, kotlinx.coroutines, kotlinx.serialization — Apache 2.0",
                "SQLCipher for Android — BSD-style",
                "Bouncy Castle (bcprov) — MIT",
            ).forEachIndexed { i, t ->
                if (i > 0) GroupDivider()
                SettingsRow(t, trailing = null)
            }
        }
    }
}
