package org.openband.companion.feature.settings

enum class FieldError { EMPTY, NOT_A_NUMBER, TOO_LOW, TOO_HIGH }

sealed interface FieldResult {
    data class Valid(val value: Int) : FieldResult
    data class Invalid(val error: FieldError) : FieldResult
}

/** Inclusive integer range with parsing of user-typed text. */
class IntRule(val min: Int, val max: Int) {
    fun check(text: String): FieldResult {
        val t = text.trim()
        if (t.isEmpty()) return FieldResult.Invalid(FieldError.EMPTY)
        // Digits only: no sign, no separators, and short enough not to overflow.
        if (t.length > 9 || !t.all { it in '0'..'9' }) return FieldResult.Invalid(FieldError.NOT_A_NUMBER)
        val v = t.toInt()
        return when {
            v < min -> FieldResult.Invalid(FieldError.TOO_LOW)
            v > max -> FieldResult.Invalid(FieldError.TOO_HIGH)
            else -> FieldResult.Valid(v)
        }
    }
}

/** Limits for the goals editor. They match what `UserProfile.sanitized()` accepts, so a saved goal is never altered. */
object GoalRules {
    val steps = IntRule(1_000, 50_000)
    val calories = IntRule(800, 6_000)
    val activeMinutes = IntRule(10, 240)
    val sleepHours = IntRule(4, 12)
    val sleepMinutes = IntRule(0, 59)
    const val SLEEP_MIN_TOTAL = 240
    const val SLEEP_MAX_TOTAL = 720

    /** Total sleep goal in minutes, or null when the hour/minute fields are invalid or outside 4-12 hours. */
    fun sleepTotal(hours: FieldResult, minutes: FieldResult): Int? {
        val h = (hours as? FieldResult.Valid)?.value ?: return null
        val m = (minutes as? FieldResult.Valid)?.value ?: return null
        return (h * 60 + m).takeIf { it in SLEEP_MIN_TOTAL..SLEEP_MAX_TOTAL }
    }
}
