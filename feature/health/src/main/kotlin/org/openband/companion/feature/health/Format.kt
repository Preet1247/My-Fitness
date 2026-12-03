package org.openband.companion.feature.health

import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import org.openband.companion.core.database.UnitSystem

/** Everything shaping needs from the environment; injected so tests are deterministic. */
class ShapeContext(
    val zone: ZoneId,
    val nowMs: Long,
    val profile: org.openband.companion.core.database.UserProfile,
    val locale: Locale = Locale.getDefault(),
) {
    val today: LocalDate get() = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val units: UnitSystem get() = profile.units
}

fun formatInt(n: Number, locale: Locale = Locale.getDefault()): String = NumberFormat.getIntegerInstance(locale).format(n.toLong())

/** "7h 24m", "45m", "2h". */
fun formatDuration(minutes: Int): String {
    val m = minutes.coerceAtLeast(0)
    val h = m / 60
    val r = m % 60
    return when {
        h == 0 -> "${r}m"
        r == 0 -> "${h}h"
        else -> "${h}h ${r}m"
    }
}

/** "1:02:30" style for workout durations. */
fun formatClock(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatDistance(meters: Int, units: UnitSystem): Pair<String, String> =
    if (units == UnitSystem.METRIC) "%.2f".format(meters / 1000.0) to "km" else "%.2f".format(meters / 1609.344) to "mi"

fun formatPace(secondsPerKm: Double, units: UnitSystem): String {
    val s = if (units == UnitSystem.METRIC) secondsPerKm else secondsPerKm * 1.609344
    val total = s.toInt()
    return "%d:%02d /%s".format(total / 60, total % 60, if (units == UnitSystem.METRIC) "km" else "mi")
}

fun clockLabel(minutesOfDay: Int): String = "%02d:%02d".format((minutesOfDay / 60) % 24, minutesOfDay % 60)

fun timeOf(ms: Long, zone: ZoneId): String = Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))

fun minutesOfDay(ms: Long, zone: ZoneId): Int = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour * 60 + it.minute }

fun shortDay(d: DayOfWeek, locale: Locale): String = d.getDisplayName(TextStyle.SHORT, locale)

fun monthShort(m: Int, locale: Locale): String = java.time.Month.of(m).getDisplayName(TextStyle.SHORT, locale)

fun rangeLabel(sel: PeriodSelection, today: LocalDate, locale: Locale): String {
    val r = sel.range
    return when (sel.period) {
        Period.DAY -> {
            val d = sel.anchor
            val fmt = DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE, d MMM" else "EEE, d MMM yyyy", locale)
            when (d) {
                today -> "Today, " + d.format(DateTimeFormatter.ofPattern("d MMM", locale))
                today.minusDays(1) -> "Yesterday, " + d.format(DateTimeFormatter.ofPattern("d MMM", locale))
                else -> d.format(fmt)
            }
        }
        Period.WEEK -> {
            val last = r.endExclusive.minusDays(1)
            val f1 = DateTimeFormatter.ofPattern("d MMM", locale)
            if (r.start.month == last.month) "${r.start.dayOfMonth} – ${last.format(f1)}" else "${r.start.format(f1)} – ${last.format(f1)}"
        }
        Period.MONTH -> r.start.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
        Period.YEAR -> r.start.year.toString()
        Period.RANGE -> {
            val last = r.endExclusive.minusDays(1)
            val f = DateTimeFormatter.ofPattern(if (r.start.year == last.year && last.year == today.year) "d MMM" else "d MMM yyyy", locale)
            val span = if (r.start == last) r.start.format(f) else "${r.start.format(f)} \u2013 ${last.format(f)}"
            if (sel.custom == null && last == today) "Last ${r.dayCount} days, $span" else span
        }
    }
}
