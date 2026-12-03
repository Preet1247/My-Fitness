package org.openband.companion.feature.notifications

import kotlinx.serialization.Serializable

/** Vibration the user prefers for forwarded alerts. Stored only; applies once band forwarding is supported. */
@Serializable
enum class VibrationPattern(val title: String, val description: String, val millis: List<Long>) {
    SHORT("Short", "One short buzz", listOf(0, 200)),
    DOUBLE("Double", "Two short buzzes", listOf(0, 150, 120, 150)),
    LONG("Long", "One long buzz", listOf(0, 700)),
    PULSE("Pulse", "Three quick pulses", listOf(0, 100, 80, 100, 80, 100)),
}

/** Quiet hours as minutes after midnight; the window may wrap past midnight (22:00 to 07:00). */
@Serializable
data class QuietHours(val enabled: Boolean = false, val startMinute: Int = 22 * 60, val endMinute: Int = 7 * 60) {
    fun contains(minuteOfDay: Int): Boolean {
        if (!enabled || startMinute == endMinute) return false
        return if (startMinute < endMinute) minuteOfDay in startMinute until endMinute
        else minuteOfDay >= startMinute || minuteOfDay < endMinute
    }
}

@Serializable
data class NotificationSettings(
    val ignoreOngoing: Boolean = true,
    val ignoreSilent: Boolean = true,
    val ignoreGroupSummary: Boolean = true,
    val quietHours: QuietHours = QuietHours(),
    /** Notifications whose title or text contain any of these (case-insensitive) are ignored. */
    val muteKeywords: List<String> = emptyList(),
    val callAlerts: Boolean = false,
    val vibration: VibrationPattern = VibrationPattern.SHORT,
)

/** Metadata of one notification: no title, no text. */
data class NotificationMeta(
    val packageName: String,
    val ongoing: Boolean,
    val silent: Boolean,
    val groupSummary: Boolean = false,
)

enum class IgnoreReason(val text: String) {
    OWN_APP("Notification from OpenBand itself"),
    APP_NOT_ALLOWED("App is not on the allow list"),
    ONGOING("Ongoing notification"),
    SILENT("Silent notification"),
    GROUP_SUMMARY("Group summary"),
    QUIET_HOURS("Quiet hours"),
    KEYWORD("Muted keyword"),
}

sealed interface Decision {
    data object Forward : Decision
    data class Ignore(val reason: IgnoreReason) : Decision
}

object NotificationFilter {
    /**
     * Pure filtering decision. [text] is the notification's title+text and is consulted ONLY when keywords are
     * configured; it is never stored. Order: cheapest and most privacy-relevant checks first.
     */
    fun decide(
        meta: NotificationMeta,
        appAllowed: Boolean,
        settings: NotificationSettings,
        minuteOfDay: Int,
        ownPackage: String,
        text: () -> CharSequence? = { null },
    ): Decision {
        if (meta.packageName == ownPackage) return Decision.Ignore(IgnoreReason.OWN_APP)
        if (!appAllowed) return Decision.Ignore(IgnoreReason.APP_NOT_ALLOWED)
        if (settings.ignoreOngoing && meta.ongoing) return Decision.Ignore(IgnoreReason.ONGOING)
        if (settings.ignoreSilent && meta.silent) return Decision.Ignore(IgnoreReason.SILENT)
        if (settings.ignoreGroupSummary && meta.groupSummary) return Decision.Ignore(IgnoreReason.GROUP_SUMMARY)
        if (settings.quietHours.contains(minuteOfDay)) return Decision.Ignore(IgnoreReason.QUIET_HOURS)
        val keywords = settings.muteKeywords.map { it.trim() }.filter { it.isNotEmpty() }
        if (keywords.isNotEmpty()) {
            val haystack = text()?.toString().orEmpty()
            if (keywords.any { haystack.contains(it, ignoreCase = true) }) return Decision.Ignore(IgnoreReason.KEYWORD)
        }
        return Decision.Forward
    }

    fun formatMinute(minuteOfDay: Int): String = "%02d:%02d".format((minuteOfDay / 60) % 24, minuteOfDay % 60)

    /** Normalises user keyword input: trimmed, max 40 chars, no duplicates (case-insensitive), max 20 entries. */
    fun addKeyword(list: List<String>, raw: String): List<String> {
        val k = raw.trim().take(40)
        if (k.isEmpty() || list.any { it.equals(k, ignoreCase = true) } || list.size >= 20) return list
        return list + k
    }
}
