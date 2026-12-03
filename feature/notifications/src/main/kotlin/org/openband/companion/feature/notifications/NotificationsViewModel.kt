package org.openband.companion.feature.notifications

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.openband.companion.core.database.AppDatabase
import org.openband.companion.core.database.SecureDatabase

data class AppRow(val packageName: String, val label: String, val allowed: Boolean)

data class NotificationsUi(
    val listenerEnabled: Boolean,
    /** Short text from the host app, e.g. "Connected (read-only)" or "No band connected". */
    val bandStatus: String,
    val settings: NotificationSettings,
    val apps: List<AppRow>,
    val counts: NotificationStats.Counts,
    val callPermissionGranted: Boolean,
)

class NotificationActions(
    val onEnableListener: () -> Unit = {},
    val onToggleApp: (String, Boolean) -> Unit = { _, _ -> },
    val onIgnoreOngoing: (Boolean) -> Unit = {},
    val onIgnoreSilent: (Boolean) -> Unit = {},
    val onQuietEnabled: (Boolean) -> Unit = {},
    val onQuietStartDelta: (Int) -> Unit = {},
    val onQuietEndDelta: (Int) -> Unit = {},
    val onAddKeyword: (String) -> Unit = {},
    val onRemoveKeyword: (String) -> Unit = {},
    val onCallAlerts: (Boolean) -> Unit = {},
    val onVibration: (VibrationPattern) -> Unit = {},
    val onOpenBatterySettings: () -> Unit = {},
)

class NotificationsViewModel(private val appContext: Context, db: AppDatabase = SecureDatabase.get(appContext)) : ViewModel() {
    private val store = NotificationSettingsStore(db.settingDao())
    private val appsDao = db.notificationAppDao()
    private val tick = MutableStateFlow(0)
    private val bandStatus = MutableStateFlow("No band connected")

    /** Re-reads system state (listener enabled, permission); call from onResume. */
    fun refresh() { tick.value++ }
    fun setBandStatus(text: String) { bandStatus.value = text }

    val ui: StateFlow<NotificationsUi?> = combine(
        store.settings, appsDao.observeAll(), NotificationStats.counts, tick, bandStatus,
    ) { s, apps, counts, _, band ->
        NotificationsUi(
            listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(appContext).contains(appContext.packageName),
            bandStatus = band, settings = s,
            apps = apps.map { AppRow(it.packageName, it.label, it.allowed) },
            counts = counts,
            callPermissionGranted = ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun edit(t: (NotificationSettings) -> NotificationSettings) { viewModelScope.launch { store.update(t) } }

    fun toggleApp(pkg: String, allowed: Boolean) { viewModelScope.launch { appsDao.setAllowed(pkg, allowed) } }
    fun ignoreOngoing(on: Boolean) = edit { it.copy(ignoreOngoing = on) }
    fun ignoreSilent(on: Boolean) = edit { it.copy(ignoreSilent = on) }
    fun quietEnabled(on: Boolean) = edit { it.copy(quietHours = it.quietHours.copy(enabled = on)) }
    fun quietStartDelta(d: Int) = edit { it.copy(quietHours = it.quietHours.copy(startMinute = shift(it.quietHours.startMinute, d))) }
    fun quietEndDelta(d: Int) = edit { it.copy(quietHours = it.quietHours.copy(endMinute = shift(it.quietHours.endMinute, d))) }
    fun addKeyword(k: String) = edit { it.copy(muteKeywords = NotificationFilter.addKeyword(it.muteKeywords, k)) }
    fun removeKeyword(k: String) = edit { it.copy(muteKeywords = it.muteKeywords - k) }
    fun setCallAlerts(on: Boolean) = edit { it.copy(callAlerts = on) }
    fun setVibration(p: VibrationPattern) = edit { it.copy(vibration = p) }

    private fun shift(minute: Int, delta: Int) = ((minute + delta) % 1440 + 1440) % 1440

    companion object {
        fun factory(context: Context) = viewModelFactory { initializer { NotificationsViewModel(context.applicationContext) } }
    }
}
