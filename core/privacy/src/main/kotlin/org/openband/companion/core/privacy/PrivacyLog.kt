package org.openband.companion.core.privacy

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class PrivacyEventKind { NETWORK, BLUETOOTH, DATA, SYSTEM }

/** One audit entry. Never holds URLs with paths/queries, request bodies or health data. */
data class PrivacyLogEntry(
    val timestampMs: Long,
    val kind: PrivacyEventKind,
    /** Feature tag that asked for the action, e.g. "update-check". */
    val feature: String,
    /** Host (network) or other short target description. */
    val target: String,
    val allowed: Boolean,
    val detail: String = "",
)

/**
 * In-memory ring buffer of privacy-relevant events (network attempts, allowed or refused).
 * Not persisted: it is cleared when the process ends. A Room-backed log can be added later.
 */
class PrivacyLog(
    private val capacity: Int = 200,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    init { require(capacity > 0) }

    private val _entries = MutableStateFlow<List<PrivacyLogEntry>>(emptyList())

    /** Oldest first. */
    val entries: StateFlow<List<PrivacyLogEntry>> = _entries.asStateFlow()

    fun record(kind: PrivacyEventKind, feature: String, target: String, allowed: Boolean, detail: String = "") {
        val entry = PrivacyLogEntry(clock(), kind, feature, target, allowed, detail)
        _entries.update { (it + entry).takeLast(capacity) }
    }

    fun clear() { _entries.value = emptyList() }
}
