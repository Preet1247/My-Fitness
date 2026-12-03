package org.openband.companion.core.privacy

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.openband.companion.core.privacy.prefs.DashboardLayoutPrefs
import org.openband.companion.core.privacy.prefs.GraphPreferences
import org.openband.companion.core.privacy.prefs.GraphRange
import org.openband.companion.core.privacy.prefs.ThemeMode
import org.openband.companion.core.privacy.prefs.UserPreferencesRepository

class UserPreferencesTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var file: File
    private lateinit var repo: UserPreferencesRepository

    @Before fun setUp() {
        file = File.createTempFile("prefs", ".preferences_pb").also { it.delete() }
        repo = UserPreferencesRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
    }

    @After fun tearDown() { scope.cancel(); file.delete() }

    @Test fun defaults() = runBlocking {
        assertEquals(ThemeMode.SYSTEM, repo.themeMode.first())
        assertEquals(GraphPreferences(GraphRange.WEEK, true), repo.graphPreferences.first())
        assertEquals(DashboardLayoutPrefs(), repo.dashboardLayout.first())
    }

    @Test fun themeAndGraphRoundTrip() = runBlocking {
        repo.setThemeMode(ThemeMode.DARK)
        repo.setDefaultRange(GraphRange.MONTH)
        repo.setShowAverageLine(false)
        assertEquals(ThemeMode.DARK, repo.themeMode.first())
        assertEquals(GraphPreferences(GraphRange.MONTH, false), repo.graphPreferences.first())
    }

    @Test fun dashboardLayoutPersistsAndResets() = runBlocking {
        repo.setDashboardLayout(DashboardLayoutPrefs(listOf("SLEEP", "ACTIVITY", "SPO2"), setOf("SPO2")))
        val saved = repo.dashboardLayout.first()
        assertEquals(listOf("SLEEP", "ACTIVITY", "SPO2"), saved.order)
        assertEquals(setOf("SPO2"), saved.hidden)
        repo.resetDashboardLayout()
        assertTrue(repo.dashboardLayout.first().order.isEmpty())
    }
}
