package org.openband.companion.core.privacy.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** User-selected colour scheme. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Default time range for graphs. */
enum class GraphRange { TODAY, WEEK, MONTH }

/** Graph preferences: default time range and whether an average line is drawn. */
data class GraphPreferences(
    val defaultRange: GraphRange = GraphRange.WEEK,
    val showAverageLine: Boolean = true,
)

/**
 * Read-only view of the graph preferences. Chart / detail screens depend on this interface only,
 * so they never see the DataStore. Implemented by [UserPreferencesRepository].
 */
interface GraphPreferencesSource {
    val graphPreferences: Flow<GraphPreferences>
}

/** Dashboard card order and hidden cards as raw ids (the feature module owns the meaning of the ids). */
data class DashboardLayoutPrefs(val order: List<String> = emptyList(), val hidden: Set<String> = emptySet())

/** Persists UI preferences (theme, graph options, dashboard layout) in a DataStore. Local only. */
class UserPreferencesRepository(private val store: DataStore<Preferences>) : GraphPreferencesSource {
    constructor(context: Context) : this(context.applicationContext.userPrefsStore)

    private object Keys {
        val theme = stringPreferencesKey("theme_mode")
        val graphRange = stringPreferencesKey("graph_default_range")
        val graphAverage = booleanPreferencesKey("graph_show_average")
        val dashOrder = stringPreferencesKey("dashboard_order")
        val dashHidden = stringPreferencesKey("dashboard_hidden")
    }

    val themeMode: Flow<ThemeMode> = store.data.map { p ->
        p[Keys.theme]?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } } ?: ThemeMode.SYSTEM
    }

    override val graphPreferences: Flow<GraphPreferences> = store.data.map { p ->
        GraphPreferences(
            defaultRange = p[Keys.graphRange]?.let { v -> GraphRange.entries.firstOrNull { it.name == v } } ?: GraphRange.WEEK,
            showAverageLine = p[Keys.graphAverage] ?: true,
        )
    }

    val dashboardLayout: Flow<DashboardLayoutPrefs> = store.data.map { p ->
        DashboardLayoutPrefs(split(p[Keys.dashOrder]).distinct(), split(p[Keys.dashHidden]).toSet())
    }

    suspend fun setThemeMode(mode: ThemeMode) { store.edit { it[Keys.theme] = mode.name } }
    suspend fun setDefaultRange(range: GraphRange) { store.edit { it[Keys.graphRange] = range.name } }
    suspend fun setShowAverageLine(show: Boolean) { store.edit { it[Keys.graphAverage] = show } }

    suspend fun setDashboardLayout(layout: DashboardLayoutPrefs) {
        store.edit {
            it[Keys.dashOrder] = layout.order.joinToString(",")
            it[Keys.dashHidden] = layout.hidden.joinToString(",")
        }
    }

    suspend fun resetDashboardLayout() {
        store.edit { it.remove(Keys.dashOrder); it.remove(Keys.dashHidden) }
    }

    private fun split(s: String?): List<String> = s.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

private val Context.userPrefsStore by preferencesDataStore(name = "user_prefs")
