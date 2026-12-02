package org.openband.companion.core.database

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class Sex { UNSPECIFIED, FEMALE, MALE }

enum class UnitSystem { METRIC, IMPERIAL }

/** Local-only profile and goals. Used for calorie estimates; never leaves the device. */
data class UserProfile(
    val nickname: String = "",
    val heightCm: Int = 170,
    val weightKg: Int = 70,
    val age: Int = 30,
    val sex: Sex = Sex.UNSPECIFIED,
    val stepGoal: Int = 8_000,
    val calorieGoal: Int = 2_200,
    val activeMinutesGoal: Int = 30,
    val sleepGoalMinutes: Int = 8 * 60,
    val units: UnitSystem = UnitSystem.METRIC,
) {
    /** Mifflin-St Jeor basal energy (kcal/day); sex-neutral midpoint when unspecified. ESTIMATE. */
    val basalKcalPerDay: Int
        get() {
            val base = 10.0 * weightKg + 6.25 * heightCm - 5.0 * age
            val adj = when (sex) { Sex.MALE -> 5.0; Sex.FEMALE -> -161.0; Sex.UNSPECIFIED -> -78.0 }
            return (base + adj).toInt().coerceAtLeast(900)
        }

    /** Walking energy per step (kcal), ~0.04 at 70 kg. ESTIMATE. */
    val kcalPerStep: Double get() = 0.00057 * weightKg
}

/** Reads/writes [UserProfile] through the `app_setting` table. */
class ProfileRepository(private val dao: AppSettingDao) {
    val profile: Flow<UserProfile> = dao.observeAll().map { rows -> fromMap(rows.associate { it.key to it.value }) }

    suspend fun save(p: UserProfile) {
        toMap(p).forEach { (k, v) -> dao.put(AppSetting(k, v)) }
    }

    companion object {
        private const val P = "profile."
        fun fromMap(m: Map<String, String>): UserProfile {
            val d = UserProfile()
            fun int(k: String, def: Int) = m[P + k]?.toIntOrNull() ?: def
            return UserProfile(
                nickname = m[P + "nickname"] ?: d.nickname,
                heightCm = int("heightCm", d.heightCm),
                weightKg = int("weightKg", d.weightKg),
                age = int("age", d.age),
                sex = m[P + "sex"]?.let { s -> Sex.entries.firstOrNull { it.name == s } } ?: d.sex,
                stepGoal = int("stepGoal", d.stepGoal),
                calorieGoal = int("calorieGoal", d.calorieGoal),
                activeMinutesGoal = int("activeMinutesGoal", d.activeMinutesGoal),
                sleepGoalMinutes = int("sleepGoalMinutes", d.sleepGoalMinutes),
                units = m[P + "units"]?.let { s -> UnitSystem.entries.firstOrNull { it.name == s } } ?: d.units,
            )
        }

        fun toMap(p: UserProfile): Map<String, String> = mapOf(
            P + "nickname" to p.nickname,
            P + "heightCm" to p.heightCm.toString(),
            P + "weightKg" to p.weightKg.toString(),
            P + "age" to p.age.toString(),
            P + "sex" to p.sex.name,
            P + "stepGoal" to p.stepGoal.toString(),
            P + "calorieGoal" to p.calorieGoal.toString(),
            P + "activeMinutesGoal" to p.activeMinutesGoal.toString(),
            P + "sleepGoalMinutes" to p.sleepGoalMinutes.toString(),
            P + "units" to p.units.name,
        )
    }
}
