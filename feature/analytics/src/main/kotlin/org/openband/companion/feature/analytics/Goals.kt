package org.openband.companion.feature.analytics

import java.time.LocalDate
import org.openband.companion.feature.health.DateRange

/** Goal achievement over a range. [percentMet] is null when no day in the range has data. */
class GoalStats(
    val daysTracked: Int,
    val daysMet: Int,
    val percentMet: Int?,
    val currentStreak: Int,
    val longestStreak: Int,
    val longestStart: LocalDate?,
    val longestEnd: LocalDate?,
)

object Goals {
    /**
     * Streaks and hit-rate for one goal. A day counts as met when its value >= [goal]; a day with no value is not met
     * (it breaks a streak) and is not counted as tracked. Days after [today] are ignored. The current streak counts
     * back from today when today already met the goal, otherwise from yesterday (today is not over yet).
     *
     * Goals come from the profile ([org.openband.companion.core.database.UserProfile]: stepGoal, sleepGoalMinutes,
     * calorieGoal), read through the profile repository over the `app_setting` table.
     * TODO(Worker A): when the DataStore-backed goals preference interface lands in feature/settings, read goals from it
     *  instead of UserProfile; callers only pass the numeric goal so nothing here changes.
     */
    fun stats(values: Map<LocalDate, Double>, goal: Double, range: DateRange, today: LocalDate): GoalStats {
        val last = minOf(range.endExclusive.minusDays(1), today)
        var tracked = 0
        var met = 0
        var longest = 0
        var longStart: LocalDate? = null
        var longEnd: LocalDate? = null
        var run = 0
        var runStart: LocalDate? = null
        var d = range.start
        while (!d.isAfter(last)) {
            val v = values[d]
            if (v != null) tracked++
            if (v != null && v >= goal) {
                met++
                if (run == 0) runStart = d
                run++
                if (run > longest) { longest = run; longStart = runStart; longEnd = d }
            } else run = 0
            d = d.plusDays(1)
        }
        var cur = 0
        var c = if (values[today]?.let { it >= goal } == true) today else today.minusDays(1)
        while (!c.isBefore(range.start) && values[c]?.let { it >= goal } == true) { cur++; c = c.minusDays(1) }
        return GoalStats(tracked, met, if (tracked == 0) null else met * 100 / tracked, cur, longest, longStart, longEnd)
    }
}
