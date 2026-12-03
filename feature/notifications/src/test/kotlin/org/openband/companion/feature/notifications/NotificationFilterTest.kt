package org.openband.companion.feature.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterTest {
    private val own = "org.openband.companion"
    private val meta = NotificationMeta("com.chat", ongoing = false, silent = false)
    private val base = NotificationSettings()

    private fun decide(m: NotificationMeta = meta, allowed: Boolean = true, s: NotificationSettings = base, minute: Int = 12 * 60, text: String? = null) =
        NotificationFilter.decide(m, allowed, s, minute, own) { text }

    @Test fun allowedPlainNotificationForwards() = assertEquals(Decision.Forward, decide())

    @Test fun appsAreOffUnlessAllowed() = assertEquals(Decision.Ignore(IgnoreReason.APP_NOT_ALLOWED), decide(allowed = false))

    @Test fun ownNotificationsAreNeverForwarded() =
        assertEquals(Decision.Ignore(IgnoreReason.OWN_APP), decide(NotificationMeta(own, false, false)))

    @Test fun ongoingAndSilentFollowTheirSwitches() {
        assertEquals(Decision.Ignore(IgnoreReason.ONGOING), decide(meta.copy(ongoing = true)))
        assertEquals(Decision.Forward, decide(meta.copy(ongoing = true), s = base.copy(ignoreOngoing = false)))
        assertEquals(Decision.Ignore(IgnoreReason.SILENT), decide(meta.copy(silent = true)))
        assertEquals(Decision.Forward, decide(meta.copy(silent = true), s = base.copy(ignoreSilent = false)))
    }

    @Test fun groupSummariesAreIgnoredByDefault() = assertEquals(Decision.Ignore(IgnoreReason.GROUP_SUMMARY), decide(meta.copy(groupSummary = true)))

    @Test fun quietHoursSameDayWindow() {
        val q = QuietHours(true, 13 * 60, 15 * 60)
        assertFalse(q.contains(12 * 60 + 59)); assertTrue(q.contains(13 * 60)); assertTrue(q.contains(14 * 60 + 59)); assertFalse(q.contains(15 * 60))
    }

    @Test fun quietHoursWrapPastMidnight() {
        val q = QuietHours(true, 22 * 60, 7 * 60)
        assertTrue(q.contains(23 * 60)); assertTrue(q.contains(0)); assertTrue(q.contains(6 * 60 + 59))
        assertFalse(q.contains(7 * 60)); assertFalse(q.contains(12 * 60)); assertFalse(q.contains(21 * 60 + 59))
    }

    @Test fun disabledOrEmptyQuietWindowNeverSuppresses() {
        assertFalse(QuietHours(false, 0, 1439).contains(100))
        assertFalse(QuietHours(true, 600, 600).contains(600))
    }

    @Test fun quietHoursDecision() {
        val s = base.copy(quietHours = QuietHours(true, 22 * 60, 7 * 60))
        assertEquals(Decision.Ignore(IgnoreReason.QUIET_HOURS), decide(s = s, minute = 23 * 60))
        assertEquals(Decision.Forward, decide(s = s, minute = 8 * 60))
    }

    @Test fun keywordsMatchCaseInsensitively() {
        val s = base.copy(muteKeywords = listOf("Promo", " sale "))
        assertEquals(Decision.Ignore(IgnoreReason.KEYWORD), decide(s = s, text = "Big PROMO today"))
        assertEquals(Decision.Ignore(IgnoreReason.KEYWORD), decide(s = s, text = "summer sale!"))
        assertEquals(Decision.Forward, decide(s = s, text = "Lunch at noon?"))
    }

    @Test fun textIsNotReadWhenNoKeywordsAreConfigured() {
        var read = false
        NotificationFilter.decide(meta, true, base, 0, own) { read = true; "secret" }
        assertFalse("notification text must not be touched without keywords", read)
    }

    @Test fun cheapChecksRunBeforeTextIsRead() {
        var read = false
        NotificationFilter.decide(meta, false, base.copy(muteKeywords = listOf("x")), 0, own) { read = true; "x" }
        assertFalse(read)
    }

    @Test fun keywordListIsNormalised() {
        var l = emptyList<String>()
        l = NotificationFilter.addKeyword(l, "  Sale ")
        l = NotificationFilter.addKeyword(l, "sale")
        l = NotificationFilter.addKeyword(l, "   ")
        assertEquals(listOf("Sale"), l)
        assertEquals(40, NotificationFilter.addKeyword(emptyList(), "x".repeat(100)).single().length)
        var full = emptyList<String>()
        repeat(30) { full = NotificationFilter.addKeyword(full, "k$it") }
        assertEquals(20, full.size)
    }

    @Test fun formatMinute() { assertEquals("07:30", NotificationFilter.formatMinute(450)); assertEquals("00:00", NotificationFilter.formatMinute(0)) }

    @Test fun vibrationPatternsStartWithZeroDelay() = VibrationPattern.entries.forEach { assertEquals(0L, it.millis.first()) }
}
