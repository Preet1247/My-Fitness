package org.openband.companion.core.protocol

/**
 * Evidence status of a protocol constant or layout (see CLAUDE.md "Evidence labels").
 *
 * [Verified] means seen in REA evidence (static analysis of the reference app); it does NOT yet
 * mean confirmed on a real band. Code that would write to a band must not rely on anything that
 * is not device-verified.
 */
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION,
    AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER,
)
annotation class Verified(val source: String)

/** Derived from evidence by reasoning, not directly observed. */
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION,
    AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER,
)
annotation class Inferred(val source: String)

/** Not supported by any evidence yet (UNKNOWN) or ambiguous; do not rely on it for band I/O. */
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION,
    AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER,
)
annotation class Unverified(val source: String)
