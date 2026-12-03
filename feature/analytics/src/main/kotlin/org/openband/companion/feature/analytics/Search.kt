package org.openband.companion.feature.analytics

import java.time.LocalDate
import kotlin.math.roundToInt
import org.openband.companion.feature.health.DayAgg
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.formatDuration
import org.openband.companion.feature.health.formatInt

/** What a day is searched by. Each field maps to one value per local day. */
enum class SearchField(val label: String, val metric: Metric, val unit: String) {
    STEPS_TOTAL("Steps (total)", Metric.STEPS, "steps"),
    HR_AVG("Heart rate (average)", Metric.HEART_RATE, "bpm"),
    HR_MAX("Heart rate (highest)", Metric.HEART_RATE, "bpm"),
    HR_MIN("Heart rate (lowest)", Metric.HEART_RATE, "bpm"),
    SPO2_AVG("Blood oxygen (average)", Metric.SPO2, "%"),
    SPO2_MIN("Blood oxygen (lowest)", Metric.SPO2, "%"),
    STRESS_AVG("Stress (average)", Metric.STRESS, "score"),
    SLEEP_MINUTES("Sleep (duration)", Metric.SLEEP, "min"),
}

/** [min]/[max] are inclusive thresholds in the field's unit (sleep: minutes); null = unbounded. */
class SearchHit(val date: LocalDate, val value: Double, val text: String, val demo: Boolean)

object Search {
    fun valueOf(field: SearchField, a: DayAgg): Double = when (field) {
        SearchField.STEPS_TOTAL -> a.total.toDouble()
        SearchField.HR_AVG, SearchField.SPO2_AVG, SearchField.STRESS_AVG -> a.mean
        SearchField.HR_MAX -> a.max.toDouble()
        SearchField.HR_MIN, SearchField.SPO2_MIN -> a.min.toDouble()
        SearchField.SLEEP_MINUTES -> error("sleep is searched with filterSleep")
    }

    fun text(field: SearchField, v: Double, locale: java.util.Locale = java.util.Locale.getDefault()) = when (field) {
        SearchField.STEPS_TOTAL -> formatInt(v.roundToInt(), locale) + " steps"
        SearchField.SLEEP_MINUTES -> formatDuration(v.roundToInt())
        SearchField.SPO2_AVG, SearchField.SPO2_MIN -> "${v.roundToInt()}%"
        SearchField.STRESS_AVG -> "${v.roundToInt()}"
        else -> "${v.roundToInt()} bpm"
    }

    private fun matches(v: Double, min: Double?, max: Double?) = (min == null || v >= min) && (max == null || v <= max)

    /** Days of [days] whose value for [field] is within [min]..[max], newest first. */
    fun filterDaily(days: List<DayAgg>, field: SearchField, min: Double?, max: Double?, demo: Boolean, locale: java.util.Locale = java.util.Locale.getDefault()): List<SearchHit> =
        days.map { it to valueOf(field, it) }.filter { matches(it.second, min, max) }
            .map { (a, v) -> SearchHit(a.date, v, text(field, v, locale), demo) }.sortedByDescending { it.date }

    fun filterSleep(minutesByDate: Map<LocalDate, Int>, min: Double?, max: Double?, demo: Boolean): List<SearchHit> =
        minutesByDate.filter { matches(it.value.toDouble(), min, max) }
            .map { (d, m) -> SearchHit(d, m.toDouble(), text(SearchField.SLEEP_MINUTES, m.toDouble()), demo) }.sortedByDescending { it.date }
}
