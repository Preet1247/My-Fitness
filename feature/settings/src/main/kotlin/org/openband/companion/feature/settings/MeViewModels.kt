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

class DemoDataViewModel(private val store: () -> DemoDataStore) : ViewModel() {
    val hasDemo: StateFlow<Boolean> by lazy { store().hasDemoData.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false) }
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun load() = run("Demo data for 30 days loaded") { store().load() }
    fun remove() = run("Demo data removed. Your own data was not touched.") { store().remove() }

    private fun run(done: String, block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            _message.value = try { block(); done } catch (e: Exception) { "Failed: ${e.javaClass.simpleName}" }
            _busy.value = false
        }
    }

    companion object {
        fun factory(store: () -> DemoDataStore) = viewModelFactory { initializer { DemoDataViewModel(store) } }
    }
}
