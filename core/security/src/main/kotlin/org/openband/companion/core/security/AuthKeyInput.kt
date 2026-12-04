package org.openband.companion.core.security

/**
 * Parses a band authentication key the user types or pastes in: their own 16-byte key, written as 32 hex digits.
 *
 * OpenBand never invents or guesses a key and never fetches one from Xiaomi's servers (docs/XIAOMI_ACCOUNT_AUTH.md).
 * This only checks that what was typed is well formed, so a typo is caught before the key is stored.
 *
 * Accepted: 32 hex digits, upper or lower case, optionally prefixed with `0x`, optionally separated by spaces, `:` or
 * `-` (as copied from various tools). Rejected: wrong length, non-hex characters, and an all-zero key (never a real key).
 */
object AuthKeyInput {
    const val KEY_BYTES = 16

    sealed interface Result {
        class Valid(val key: ByteArray) : Result
        data class Invalid(val reason: String) : Result
    }

    fun parse(text: String): Result {
        var s = text.trim()
        if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2)
        s = s.filterNot { it == ' ' || it == ':' || it == '-' || it == '\n' || it == '\t' }
        if (s.isEmpty()) return Result.Invalid("Enter the key")
        if (s.any { it.digitToIntOrNull(16) == null }) return Result.Invalid("Only the digits 0-9 and letters A-F are allowed")
        if (s.length != KEY_BYTES * 2) return Result.Invalid("The key must be 32 hex digits (16 bytes); this has ${s.length}")
        val key = ByteArray(KEY_BYTES) { i -> ((s[2 * i].digitToInt(16) shl 4) or s[2 * i + 1].digitToInt(16)).toByte() }
        if (key.all { it == 0.toByte() }) return Result.Invalid("An all-zero key is not a real key")
        return Result.Valid(key)
    }

    /** Safe display of a stored key: never the key itself, only a short fingerprint so two keys can be told apart. */
    fun fingerprint(key: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(key)
        return digest.take(3).joinToString("") { "%02X".format(it) }
    }
}
