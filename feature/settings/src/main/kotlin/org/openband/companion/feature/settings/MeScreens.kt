package org.openband.companion.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import org.openband.companion.core.database.Sex
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.designsystem.GroupDivider
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.ScreenPadding
import org.openband.companion.core.designsystem.SettingsGroup
import org.openband.companion.core.designsystem.SettingsRow
import org.openband.companion.core.designsystem.health
import org.openband.companion.core.privacy.prefs.GraphPreferences
import org.openband.companion.core.privacy.prefs.GraphRange
import org.openband.companion.core.privacy.prefs.ThemeMode

/** Everything the Me tab can trigger. All no-ops by default, so screenshots and tests can ignore them. */
class MeActions(
    val onEditProfile: () -> Unit = {},
    val onEditGoals: () -> Unit = {},
    val onUnits: (UnitSystem) -> Unit = {},
    val onTheme: (ThemeMode) -> Unit = {},
    val onGraphRange: (GraphRange) -> Unit = {},
    val onShowAverage: (Boolean) -> Unit = {},
    val onNotifications: () -> Unit = {},
    val onPrivacy: () -> Unit = {},
    val onBackup: () -> Unit = {},
    val onData: () -> Unit = {},
    val onDemo: () -> Unit = {},
    val onAbout: () -> Unit = {},
    val onAnalytics: () -> Unit = {},
)

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

/** Me tab: profile, personalisation (theme, goals, units, graphs), notifications entry and the privacy/data sections. */
@Composable
fun MeScreen(
    profile: UserProfile,
    demoActive: Boolean,
    themeMode: ThemeMode,
    graphPrefs: GraphPreferences,
    modifier: Modifier = Modifier,
    actions: MeActions = MeActions(),
) {
    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.me_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            OBCard(Modifier.fillMaxWidth(), onClick = actions.onEditProfile) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                        Text(profile.nickname.take(1).uppercase().ifEmpty { "?" }, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimary)
                    }
                    Column(Modifier.padding(start = 16.dp).weight(1f)) {
                        Text(profile.nickname.ifBlank { stringResource(R.string.me_profile_setup) }, style = MaterialTheme.typography.titleLarge)
                        Text(profileSummary(profile), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.Lock, null, Modifier.size(14.dp).padding(top = 2.dp), tint = MaterialTheme.health.success)
                            Text(stringResource(R.string.me_profile_local), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.health.success)
                        }
                    }
                }
            }
            if (demoActive) InfoBanner(stringResource(R.string.me_demo_banner), Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary)

            // Appearance
            OBCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.DarkMode, MaterialTheme.colorScheme.primary)
                    Heading(stringResource(R.string.me_theme), Modifier.padding(start = 14.dp))
                }
                OptionSegmented(
                    listOf(stringResource(R.string.me_theme_system), stringResource(R.string.me_theme_light), stringResource(R.string.me_theme_dark)),
                    themeMode.ordinal, { actions.onTheme(ThemeMode.entries[it]) }, Modifier.padding(top = 14.dp),
                )
            }

            val nf = NumberFormat.getIntegerInstance()
            SettingsGroup(header = stringResource(R.string.me_section_goals)) {
                SettingsRow(stringResource(R.string.me_goal_steps), subtitle = stringResource(R.string.me_goal_steps_value, nf.format(profile.stepGoal)), icon = Icons.AutoMirrored.Rounded.DirectionsWalk, iconColor = MaterialTheme.health.steps, onClick = actions.onEditGoals)
                GroupDivider()
                SettingsRow(stringResource(R.string.me_goal_calories), subtitle = stringResource(R.string.me_goal_calories_value, nf.format(profile.calorieGoal)), icon = Icons.Rounded.LocalFireDepartment, iconColor = MaterialTheme.health.calories, onClick = actions.onEditGoals)
                GroupDivider()
                SettingsRow(stringResource(R.string.me_goal_active), subtitle = stringResource(R.string.me_goal_active_value, profile.activeMinutesGoal), icon = Icons.Rounded.Timer, iconColor = MaterialTheme.health.activeMinutes, onClick = actions.onEditGoals)
                GroupDivider()
                SettingsRow(stringResource(R.string.me_goal_sleep), subtitle = stringResource(R.string.me_goal_sleep_value, profile.sleepGoalMinutes / 60, profile.sleepGoalMinutes % 60), icon = Icons.Rounded.Bedtime, iconColor = MaterialTheme.health.sleep, onClick = actions.onEditGoals)
            }

            OBCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Straighten, MaterialTheme.colorScheme.primary)
                    Heading(stringResource(R.string.me_units), Modifier.padding(start = 14.dp))
                }
                OptionSegmented(
                    listOf(stringResource(R.string.me_units_metric), stringResource(R.string.me_units_imperial)),
                    profile.units.ordinal, { actions.onUnits(UnitSystem.entries[it]) }, Modifier.padding(top = 14.dp),
                )
            }

            // Graph preferences
            OBCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.ShowChart, MaterialTheme.health.spo2)
                    Heading(stringResource(R.string.me_section_graphs), Modifier.padding(start = 14.dp))
                }
                Text(stringResource(R.string.me_graph_range), Modifier.padding(top = 14.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OptionSegmented(
                    listOf(stringResource(R.string.me_graph_range_today), stringResource(R.string.me_graph_range_week), stringResource(R.string.me_graph_range_month)),
                    graphPrefs.defaultRange.ordinal, { actions.onGraphRange(GraphRange.entries[it]) },
                )
                val avgLabel = stringResource(R.string.me_graph_average)
                val on = stringResource(R.string.me_on)
                val off = stringResource(R.string.me_off)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(avgLabel, style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.me_graph_average_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = graphPrefs.showAverageLine, onCheckedChange = actions.onShowAverage,
                        modifier = Modifier.semantics { stateDescription = if (graphPrefs.showAverageLine) on else off },
                    )
                }
            }

            SettingsGroup(header = stringResource(R.string.me_section_analytics)) {
                SettingsRow(stringResource(R.string.me_analytics), subtitle = stringResource(R.string.me_analytics_hint), icon = Icons.Rounded.Insights, onClick = actions.onAnalytics)
            }
            SettingsGroup(header = stringResource(R.string.me_section_notifications)) {
                SettingsRow(stringResource(R.string.me_notifications), subtitle = stringResource(R.string.me_notifications_hint), icon = Icons.Rounded.Notifications, onClick = actions.onNotifications)
            }
            SettingsGroup(header = stringResource(R.string.me_section_privacy)) {
                SettingsRow(stringResource(R.string.me_privacy_centre), subtitle = stringResource(R.string.me_privacy_centre_hint), icon = Icons.Rounded.Shield, onClick = actions.onPrivacy)
                GroupDivider()
                SettingsRow(stringResource(R.string.me_backup), subtitle = stringResource(R.string.me_backup_hint), icon = Icons.Rounded.Backup, onClick = actions.onBackup)
                GroupDivider()
                SettingsRow(stringResource(R.string.me_data), subtitle = stringResource(R.string.me_data_hint), icon = Icons.Rounded.Storage, onClick = actions.onData)
            }
            SettingsGroup(header = stringResource(R.string.me_section_more)) {
                SettingsRow(stringResource(R.string.me_demo), subtitle = stringResource(R.string.me_demo_hint), icon = Icons.Rounded.Code, onClick = actions.onDemo)
                GroupDivider()
                SettingsRow(stringResource(R.string.me_about), subtitle = stringResource(R.string.me_about_hint), icon = Icons.Rounded.Info, onClick = actions.onAbout)
            }
        }
    }
}

@Composable
private fun profileSummary(p: UserProfile): String {
    val h = if (p.units == UnitSystem.METRIC) stringResource(R.string.profile_height_value, p.heightCm) else "${(p.heightCm / 2.54).toInt() / 12}′ ${(p.heightCm / 2.54).toInt() % 12}″"
    val w = if (p.units == UnitSystem.METRIC) stringResource(R.string.profile_weight_value, p.weightKg) else "${(p.weightKg * 2.20462).toInt()} lb"
    val sex = when (p.sex) {
        Sex.FEMALE -> stringResource(R.string.me_sex_female)
        Sex.MALE -> stringResource(R.string.me_sex_male)
        Sex.UNSPECIFIED -> null
    }
    return listOfNotNull(h, w, stringResource(R.string.me_profile_summary_age, p.age), sex).joinToString(" · ")
}

@Composable
private fun StepperRow(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
        FilledTonalIconButton(onClick = onMinus) { Icon(Icons.Rounded.Remove, stringResource(R.string.profile_decrease, label)) }
        Box(Modifier.size(8.dp))
        FilledTonalIconButton(onClick = onPlus) { Icon(Icons.Rounded.Add, stringResource(R.string.profile_increase, label)) }
    }
}

/** Nickname, body data (for calorie estimates) and sex. Local only. */
@Composable
fun ProfileEditScreen(profile: UserProfile, onChange: (UserProfile.() -> UserProfile) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold(stringResource(R.string.profile_title), onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = profile.nickname, onValueChange = { v -> onChange { copy(nickname = v) } },
                label = { Text(stringResource(R.string.profile_nickname)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(),
            )
            val heightLabel = stringResource(R.string.profile_height)
            val weightLabel = stringResource(R.string.profile_weight)
            val ageLabel = stringResource(R.string.profile_age)
            StepperRow(heightLabel, stringResource(R.string.profile_height_value, profile.heightCm), { onChange { copy(heightCm = heightCm - 1) } }, { onChange { copy(heightCm = heightCm + 1) } })
            StepperRow(weightLabel, stringResource(R.string.profile_weight_value, profile.weightKg), { onChange { copy(weightKg = weightKg - 1) } }, { onChange { copy(weightKg = weightKg + 1) } })
            StepperRow(ageLabel, stringResource(R.string.profile_age_value, profile.age), { onChange { copy(age = age - 1) } }, { onChange { copy(age = age + 1) } })
            Text(stringResource(R.string.profile_sex), Modifier.padding(top = 8.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OptionSegmented(
                listOf(stringResource(R.string.me_sex_unset), stringResource(R.string.me_sex_female), stringResource(R.string.me_sex_male)),
                profile.sex.ordinal, { onChange { copy(sex = Sex.entries[it]) } },
            )
        }
        Text(stringResource(R.string.profile_privacy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GoalField(
    label: String, text: String, onText: (String) -> Unit, rule: IntRule, modifier: Modifier = Modifier,
) {
    val result = rule.check(text)
    val error = (result as? FieldResult.Invalid)?.error
    val hint = stringResource(R.string.goals_range_hint, rule.min, rule.max)
    OutlinedTextField(
        value = text, onValueChange = { onText(it.take(6)) }, label = { Text(label) }, singleLine = true,
        isError = error != null, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = {
            Text(
                when (error) {
                    null -> hint
                    FieldError.EMPTY -> stringResource(R.string.goals_error_empty)
                    FieldError.NOT_A_NUMBER -> stringResource(R.string.goals_error_number)
                    FieldError.TOO_LOW -> stringResource(R.string.goals_error_low, rule.min)
                    FieldError.TOO_HIGH -> stringResource(R.string.goals_error_high, rule.max)
                },
            )
        },
    )
}

/** Goals editor with validation: values are saved only when every field is within its allowed range. */
@Composable
fun GoalsScreen(profile: UserProfile, onChange: (UserProfile.() -> UserProfile) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    var steps by rememberSaveable { mutableStateOf(profile.stepGoal.toString()) }
    var calories by rememberSaveable { mutableStateOf(profile.calorieGoal.toString()) }
    var active by rememberSaveable { mutableStateOf(profile.activeMinutesGoal.toString()) }
    var sleepH by rememberSaveable { mutableStateOf((profile.sleepGoalMinutes / 60).toString()) }
    var sleepM by rememberSaveable { mutableStateOf((profile.sleepGoalMinutes % 60).toString()) }

    val stepsR = GoalRules.steps.check(steps)
    val calR = GoalRules.calories.check(calories)
    val activeR = GoalRules.activeMinutes.check(active)
    val hR = GoalRules.sleepHours.check(sleepH)
    val mR = GoalRules.sleepMinutes.check(sleepM)
    val sleepTotal = GoalRules.sleepTotal(hR, mR)
    val allValid = stepsR is FieldResult.Valid && calR is FieldResult.Valid && activeR is FieldResult.Valid && sleepTotal != null

    OBScaffold(stringResource(R.string.goals_title), onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GoalField(stringResource(R.string.goals_steps), steps, { steps = it }, GoalRules.steps, Modifier.fillMaxWidth())
                GoalField(stringResource(R.string.goals_calories), calories, { calories = it }, GoalRules.calories, Modifier.fillMaxWidth())
                GoalField(stringResource(R.string.goals_active), active, { active = it }, GoalRules.activeMinutes, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GoalField(stringResource(R.string.goals_sleep_hours), sleepH, { sleepH = it }, GoalRules.sleepHours, Modifier.weight(1f))
                    GoalField(stringResource(R.string.goals_sleep_minutes), sleepM, { sleepM = it }, GoalRules.sleepMinutes, Modifier.weight(1f))
                }
                if (hR is FieldResult.Valid && mR is FieldResult.Valid && sleepTotal == null) {
                    Text(stringResource(R.string.goals_error_sleep_total), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Button(
            onClick = {
                val s = (stepsR as FieldResult.Valid).value
                val c = (calR as FieldResult.Valid).value
                val a = (activeR as FieldResult.Valid).value
                onChange { copy(stepGoal = s, calorieGoal = c, activeMinutesGoal = a, sleepGoalMinutes = sleepTotal!!) }
                onBack()
            },
            enabled = allValid, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.goals_save)) }
        Text(stringResource(R.string.goals_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Load / remove clearly marked synthetic data. */
@Composable
fun DemoDataScreen(hasDemo: Boolean, busy: Boolean, message: DemoMessage?, onLoad: () -> Unit, onRemove: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold(stringResource(R.string.demo_title), onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary, size = 44.dp)
                Text(stringResource(if (hasDemo) R.string.demo_loaded else R.string.demo_none), Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleLarge)
            }
            Text(stringResource(R.string.demo_body), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onLoad, enabled = !busy, modifier = Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Science, null, Modifier.size(18.dp)); Text(stringResource(if (hasDemo) R.string.demo_reload else R.string.demo_load), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = onRemove, enabled = !busy && hasDemo, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(18.dp)); Text(stringResource(R.string.demo_remove), Modifier.padding(start = 8.dp))
            }
        }
        message?.let {
            Text(
                stringResource(
                    when (it) {
                        DemoMessage.LOADED -> R.string.demo_msg_loaded
                        DemoMessage.REMOVED -> R.string.demo_msg_removed
                        DemoMessage.FAILED -> R.string.demo_msg_failed
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
fun AboutScreen(versionName: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold(stringResource(R.string.about_title), onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, size = 64.dp)
                Text("OpenBand", style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.about_version, versionName), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.about_tagline), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingsGroup(header = stringResource(R.string.about_licences)) {
            listOf(R.string.about_lic_androidx, R.string.about_lic_icons, R.string.about_lic_kotlin, R.string.about_lic_sqlcipher, R.string.about_lic_bc).forEachIndexed { i, t ->
                if (i > 0) GroupDivider()
                SettingsRow(stringResource(t), trailing = null)
            }
        }
    }
}
