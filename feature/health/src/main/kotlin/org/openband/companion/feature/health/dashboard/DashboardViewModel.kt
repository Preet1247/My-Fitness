package org.openband.companion.feature.health.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.openband.companion.core.privacy.prefs.DashboardLayoutPrefs
import org.openband.companion.core.privacy.prefs.UserPreferencesRepository
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.HealthRepository

/** Where the dashboard layout is persisted. [UserPreferencesRepository] is the production implementation. */
interface DashboardLayoutStore {
    val layout: Flow<DashboardLayout>
    suspend fun save(layout: DashboardLayout)
    suspend fun reset()
}

class PrefsDashboardLayoutStore(private val prefs: UserPreferencesRepository) : DashboardLayoutStore {
    override val layout: Flow<DashboardLayout> = prefs.dashboardLayout.map { DashboardLayout.from(it.order, it.hidden) }
    override suspend fun save(layout: DashboardLayout) = prefs.setDashboardLayout(DashboardLayoutPrefs(layout.orderIds(), layout.hiddenIds()))
    override suspend fun reset() = prefs.resetDashboardLayout()
}

/** Health tab: data, device overview and the user's card layout. */
class DashboardViewModel(
    repo: HealthRepository,
    private val store: DashboardLayoutStore,
    device: Flow<DeviceOverviewUi>,
    env: Environment = Environment(),
) : ViewModel() {
    private val started = SharingStarted.WhileSubscribed(5_000)
    private val mutex = Mutex()

    val ui: StateFlow<DashboardUi?> = dashboardUi(repo, env).stateIn(viewModelScope, started, null)
    val device: StateFlow<DeviceOverviewUi> = device.stateIn(viewModelScope, started, DeviceOverviewUi())
    val layout: StateFlow<DashboardLayout> = store.layout.stateIn(viewModelScope, started, DashboardLayout.DEFAULT)

    private fun edit(change: (DashboardLayout) -> DashboardLayout) {
        viewModelScope.launch { mutex.withLock { store.save(change(store.layout.first())) } }
    }

    fun move(card: DashboardCard, delta: Int) = edit { it.move(card, delta) }
    fun toggle(card: DashboardCard) = edit { it.toggle(card) }
    fun reset() { viewModelScope.launch { mutex.withLock { store.reset() } } }

    companion object {
        fun factory(repo: HealthRepository, store: DashboardLayoutStore, device: Flow<DeviceOverviewUi>, env: Environment = Environment()) =
            viewModelFactory { initializer { DashboardViewModel(repo, store, device, env) } }
    }
}
