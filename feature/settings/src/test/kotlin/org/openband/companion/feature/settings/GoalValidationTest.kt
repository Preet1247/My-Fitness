package org.openband.companion.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.openband.companion.core.database.UserProfile

class GoalValidationTest {
    private fun invalid(e: FieldError) = FieldResult.Invalid(e)

    @Test fun acceptsBoundaries() {
        assertEquals(FieldResult.Valid(1_000), GoalRules.steps.check("1000"))
        assertEquals(FieldResult.Valid(50_000), GoalRules.steps.check(" 50000 "))
    }

    @Test fun rejectsOutOfRange() {
        assertEquals(invalid(FieldError.TOO_LOW), GoalRules.steps.check("999"))
        assertEquals(invalid(FieldError.TOO_HIGH), GoalRules.steps.check("50001"))
        assertEquals(invalid(FieldError.TOO_LOW), GoalRules.calories.check("0"))
        assertEquals(invalid(FieldError.TOO_HIGH), GoalRules.activeMinutes.check("241"))
    }

    @Test fun rejectsNonNumbers() {
        assertEquals(invalid(FieldError.EMPTY), GoalRules.steps.check("  "))
        assertEquals(invalid(FieldError.NOT_A_NUMBER), GoalRules.steps.check("8k"))
        assertEquals(invalid(FieldError.NOT_A_NUMBER), GoalRules.steps.check("-5000"))
        assertEquals(invalid(FieldError.NOT_A_NUMBER), GoalRules.steps.check("99999999999999"))
    }

    @Test fun sleepTotalMustBeFourToTwelveHours() {
        fun total(h: String, m: String) = GoalRules.sleepTotal(GoalRules.sleepHours.check(h), GoalRules.sleepMinutes.check(m))
        assertEquals(480, total("8", "0"))
        assertEquals(495, total("8", "15"))
        assertEquals(720, total("12", "0"))
        assertNull(total("12", "30"))
        assertNull(total("3", "59"))
        assertNull(total("8", "60"))
        assertNull(total("", "0"))
    }

    @Test fun profileDefaultsAreWithinRules() {
        val p = UserProfile()
        assertEquals(FieldResult.Valid(p.stepGoal), GoalRules.steps.check(p.stepGoal.toString()))
        assertEquals(FieldResult.Valid(p.calorieGoal), GoalRules.calories.check(p.calorieGoal.toString()))
        assertEquals(FieldResult.Valid(p.activeMinutesGoal), GoalRules.activeMinutes.check(p.activeMinutesGoal.toString()))
        assertEquals(p.sleepGoalMinutes, GoalRules.sleepTotal(FieldResult.Valid(p.sleepGoalMinutes / 60), FieldResult.Valid(p.sleepGoalMinutes % 60)))
    }

    @Test fun sanitizedKeepsValidGoalsUnchanged() {
        val p = UserProfile(stepGoal = 12_000, calorieGoal = 2_500, activeMinutesGoal = 45, sleepGoalMinutes = 450)
        assertEquals(p, p.sanitized())
    }
}
