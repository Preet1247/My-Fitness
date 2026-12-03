package org.openband.companion.feature.notifications

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.openband.companion.core.database.NotificationApp
import org.openband.companion.core.database.SecureDatabase

/**
 * Listens for posted notifications ONLY to evaluate the user's filters and to learn which apps exist, so the
 * allow list can be shown. Forwarding to the band is not possible yet, so nothing is sent anywhere.
 *
 * Privacy: title/text are read only when the user configured mute keywords, only inside the in-memory filter
 * decision, and are never stored or logged. What is stored: package name, app label, allow flag, last-seen time.
 */
class OpenBandNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var settings = NotificationSettings()

    private val store by lazy { NotificationSettingsStore(SecureDatabase.get(applicationContext).settingDao()) }
    private val apps by lazy { SecureDatabase.get(applicationContext).notificationAppDao() }

    override fun onCreate() {
        super.onCreate()
        scope.launch { store.settings.collect { settings = it } }
    }

    override fun onListenerConnected() { ListenerState.set(true) }
    override fun onListenerDisconnected() { ListenerState.set(false) }

    override fun onDestroy() {
        ListenerState.set(false)
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Copy the few primitives needed; never keep the StatusBarNotification.
        val pkg = sbn.packageName ?: return
        val n = sbn.notification ?: return
        val ongoing = sbn.isOngoing || n.flags and Notification.FLAG_ONGOING_EVENT != 0
        val groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0
        val silent = isSilent(sbn)
        val keywords = settings.muteKeywords
        // Only materialise text when it can matter.
        val text: CharSequence? = if (keywords.isEmpty()) null else buildString {
            n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.let { append(it).append(' ') }
            n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.let { append(it) }
        }
        val now = System.currentTimeMillis()
        val cal = Calendar.getInstance()
        val minute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        scope.launch {
            if (pkg == packageName) return@launch
            val known = apps.get(pkg)
            if (known == null) apps.put(NotificationApp(pkg, labelOf(pkg), allowed = false, lastSeenMs = now))
            else apps.touch(pkg, known.label, now)
            val decision = NotificationFilter.decide(
                NotificationMeta(pkg, ongoing, silent, groupSummary), appAllowed = known?.allowed == true,
                settings = settings, minuteOfDay = minute, ownPackage = packageName, text = { text },
            )
            NotificationStats.record(decision is Decision.Forward)
            // Intentionally no forwarding: there is no verified band path (see UI banner).
        }
    }

    private fun isSilent(sbn: StatusBarNotification): Boolean = try {
        val ranking = Ranking()
        currentRanking?.getRanking(sbn.key, ranking) == true && ranking.importance <= android.app.NotificationManager.IMPORTANCE_LOW
    } catch (e: Exception) { false }

    private fun labelOf(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString().take(60)
    } catch (e: PackageManager.NameNotFoundException) { pkg }
}
