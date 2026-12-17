package com.scannervan.app.sweep

/** Minimal description of a signal for comparison. [key] is the stored (hashed) identifier. */
data class CompareSignal(
    val key: String,
    val kind: String,
    val name: String?,
    val lastSeenMs: Long,
)

enum class BaselineMatch(val label: String) {
    NoBaseline("Observed"),
    Matched("In baseline"),
    NewSinceBaseline("New"),
    MissingFromCurrent("Not seen"),
}

data class ComparisonEntry(
    val key: String,
    val kind: String,
    val name: String?,
    val match: BaselineMatch,
    /** True if seen within the recent window. False means it has gone quiet. */
    val active: Boolean,
    val lastSeenMs: Long,
)

/**
 * Compares a sweep against a baseline. The result is descriptive only: a new or missing signal
 * is something to look at, not a finding that anything is suspicious.
 */
object SweepComparator {
    fun compare(
        current: List<CompareSignal>,
        baseline: List<CompareSignal>?,
        nowMs: Long,
        goneAfterMs: Long,
    ): List<ComparisonEntry> {
        val out = ArrayList<ComparisonEntry>()
        val baseKeys = baseline?.map { it.key }?.toSet()
        val currentKeys = current.map { it.key }.toSet()
        for (c in current) {
            val match = when {
                baseKeys == null -> BaselineMatch.NoBaseline
                c.key in baseKeys -> BaselineMatch.Matched
                else -> BaselineMatch.NewSinceBaseline
            }
            out.add(ComparisonEntry(c.key, c.kind, c.name, match, nowMs - c.lastSeenMs <= goneAfterMs, c.lastSeenMs))
        }
        if (baseline != null) {
            for (b in baseline) {
                if (b.key !in currentKeys) {
                    out.add(ComparisonEntry(b.key, b.kind, b.name, BaselineMatch.MissingFromCurrent, false, b.lastSeenMs))
                }
            }
        }
        return out
    }
}
