package org.openband.companion.feature.notifications

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import org.openband.companion.core.database.AppSetting
import org.openband.companion.core.database.AppSettingDao

/** Notification preferences, kept as one JSON value in the encrypted `app_setting` table. Contains no notification content. */
class NotificationSettingsStore(private val dao: AppSettingDao) {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

    val settings: Flow<NotificationSettings> = dao.observeAll()
        .map { rows -> decode(rows.firstOrNull { it.key == KEY }?.value) }
        .distinctUntilChanged()

    suspend fun current(): NotificationSettings = settings.first()

    suspend fun update(transform: (NotificationSettings) -> NotificationSettings) {
        val next = transform(decode(dao.get(KEY)))
        dao.put(AppSetting(KEY, json.encodeToString(NotificationSettings.serializer(), next)))
    }

    private fun decode(raw: String?): NotificationSettings =
        if (raw == null) NotificationSettings() else runCatching { json.decodeFromString(NotificationSettings.serializer(), raw) }.getOrDefault(NotificationSettings())

    companion object { const val KEY = "notifications.settings.v1" }
}

/** In-memory counters since the process started. Counts only: no package names, no content. */
object NotificationStats {
    data class Counts(val seen: Int = 0, val wouldForward: Int = 0, val ignored: Int = 0)

    private val _counts = MutableStateFlow(Counts())
    val counts: StateFlow<Counts> = _counts.asStateFlow()

    fun record(forwarded: Boolean) = _counts.update { Counts(it.seen + 1, it.wouldForward + if (forwarded) 1 else 0, it.ignored + if (forwarded) 0 else 1) }
    fun reset() { _counts.value = Counts() }
}

/** True while the system has the listener bound. */
object ListenerState {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()
    internal fun set(value: Boolean) { _connected.value = value }
}
