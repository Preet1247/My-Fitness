package org.openband.companion.core.database

/**
 * App-level stage codes for `sleep_segment.stage`. INFERRED/own numbering: the band's own stage numbering is UNKNOWN,
 * so these are the codes OpenBand itself stores until a capture proves a mapping.
 */
enum class SleepStage(val code: Int) {
    AWAKE(0), REM(1), LIGHT(2), DEEP(3);

    companion object {
        fun of(code: Int): SleepStage = entries.firstOrNull { it.code == code } ?: LIGHT
    }
}

/** App-level sport codes for `workout.type` (own numbering, not the band's). */
enum class SportType(val code: Int, val label: String) {
    RUNNING(1, "Running"),
    WALKING(2, "Walking"),
    CYCLING(3, "Cycling"),
    INDOOR(4, "Indoor"),
    SWIMMING(5, "Swimming"),
    STRENGTH(6, "Strength"),
    YOGA(7, "Yoga"),
    OTHER(99, "Other");

    companion object {
        fun of(code: Int): SportType = entries.firstOrNull { it.code == code } ?: OTHER
    }
}

/** Stress score bands (0..100). Own thresholds; not a medical classification. */
enum class StressLevel(val label: String, val range: IntRange) {
    RELAXED("Relaxed", 1..29),
    NORMAL("Normal", 30..59),
    MEDIUM("Medium", 60..79),
    HIGH("High", 80..100);

    companion object {
        fun of(score: Int): StressLevel = entries.firstOrNull { score in it.range } ?: if (score <= 0) RELAXED else HIGH
    }
}
