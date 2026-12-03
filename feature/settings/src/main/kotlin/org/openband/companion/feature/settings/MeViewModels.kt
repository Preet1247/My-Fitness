package org.openband.companion.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.openband.companion.core.database.DemoDataStore
import org.openband.companion.core.database.ProfileRepository
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.privacy.prefs.GraphPreferences
import org.openband.companion.core.privacy.prefs.GraphRange
import org.openband.companion.core.privacy.prefs.ThemeMode
import org.openband.companion.core.privacy.prefs.UserPreferencesRepository

/** Local-only profile and goals. Edits are applied immediately and persisted in the background. */
class ProfileViewModel(private val repo: ProfileRepository) : ViewModel() {
    private val _profile = MutableStateFlow(UserProfile())
    val profile: StateFlow<UserProfile> = _profile

    init { viewModelScope.launch { _profile.value = repo.profile.first() } }

    fun update(change: UserProfile.() -> UserProfile) {
        val next = _profile.value.change().sanitized()
        _profile.value = next
        viewModelScope.launch { repo.save(next) }
    }

    companion object {
        fun factory(repo: ProfileRepository) = viewModelFactory { initializer { ProfileViewModel(repo) } }
    }
}

/** Keeps values in plausible ranges so calorie estimates stay sane. */
internal fun UserProfile.sanitized() = copy(
    nickname = nickname.take(24),
    heightCm = heightCm.coerceIn(100, 230),
    weightKg = weightKg.coerceIn(30, 200),
    age = age.coerceIn(10, 100),
    stepGoal = stepGoal.coerceIn(1_000, 50_000),
    calorieGoal = calorieGoal.coerceIn(800, 6_000),
    activeMinutesGoal = activeMinutesGoal.coerceIn(10, 240),
    sleepGoalMinutes = sleepGoalMinutes.coerceIn(240, 720),
)

/** Result of a demo-data action; the screen maps it to a string resource. */
enum class DemoMessage { LOADED, REMOVED, FAILED }

class DemoDataViewModel(private val store: () -> DemoDataStore) : ViewModel() {
    val hasDemo: StateFlow<Boolean> by lazy { store().hasDemoData.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false) }
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _message = MutableStateFlow<DemoMessage?>(null)
    val message: StateFlow<DemoMessage?> = _message

    fun load() = run(DemoMessage.LOADED) { store().load() }
    fun remove() = run(DemoMessage.REMOVED) { store().remove() }

    private fun run(done: DemoMessage, block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            _message.value = try { block(); done } catch (e: Exception) { DemoMessage.FAILED }
            _busy.value = false
        }
    }

    companion object {
        fun factory(store: () -> DemoDataStore) = viewModelFactory { initializer { DemoDataViewModel(store) } }
    }
}

/** Theme and graph preferences for the Me tab. Writes go straight to the DataStore. */
class PreferencesViewModel(private val repo: UserPreferencesRepository) : ViewModel() {
    private val started = SharingStarted.WhileSubscribed(5_000)
    val themeMode: StateFlow<ThemeMode> = repo.themeMode.stateIn(viewModelScope, started, ThemeMode.SYSTEM)
    val graphPrefs: StateFlow<GraphPreferences> = repo.graphPreferences.stateIn(viewModelScope, started, GraphPreferences())

    fun setTheme(mode: ThemeMode) { viewModelScope.launch { repo.setThemeMode(mode) } }
    fun setDefaultRange(range: GraphRange) { viewModelScope.launch { repo.setDefaultRange(range) } }
    fun setShowAverage(show: Boolean) { viewModelScope.launch { repo.setShowAverageLine(show) } }

    companion object {
        fun factory(repo: UserPreferencesRepository) = viewModelFactory { initializer { PreferencesViewModel(repo) } }
    }
}
