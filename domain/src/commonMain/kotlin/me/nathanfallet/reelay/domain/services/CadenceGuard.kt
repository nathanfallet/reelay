package me.nathanfallet.reelay.domain.services

import me.nathanfallet.reelay.domain.models.accounts.CadenceRule
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The cadence rule as pure arithmetic, so it can be tested on its own.
 *
 * - **Per day** is a rolling window: no 24 h span may hold more than [CadenceRule.maxPostsPerDay]
 *   publications. Calendar days would let 4 posts at 23:00 and 4 more at 01:00 through.
 * - **Gap**: two publications are at least [CadenceRule.minGapMinutes] apart.
 */
object CadenceGuard {

    val WINDOW: Duration = 24.hours

    data class Evaluation(val reasons: List<String>, val nextAllowedAt: Instant?) {
        val allowed: Boolean get() = reasons.isEmpty()
    }

    /** Checks one more publication at [candidate] against the account's [existing] publication times. */
    fun evaluate(rule: CadenceRule, existing: List<Instant>, candidate: Instant): Evaluation {
        val reasons = violations(rule, existing, candidate)
        if (reasons.isEmpty()) return Evaluation(emptyList(), null)
        return Evaluation(reasons, nextAllowed(rule, existing, candidate))
    }

    private fun violations(rule: CadenceRule, existing: List<Instant>, candidate: Instant): List<String> {
        val reasons = mutableListOf<String>()
        val gap = rule.minGapMinutes.minutes
        existing.filter { (it - candidate).absoluteValue < gap }.minByOrNull { (it - candidate).absoluteValue }?.let { closest ->
            val apart = (closest - candidate).absoluteValue.inWholeMinutes
            reasons += "Another publication is planned at $closest, only $apart min away (the minimum gap is ${rule.minGapMinutes} min)."
        }
        val busiest = busiestWindow(existing, candidate)
        if (busiest != null && busiest.second.size + 1 > rule.maxPostsPerDay) {
            val (start, inWindow) = busiest
            reasons += "There are already ${inWindow.size} publications between $start and ${start + WINDOW} " +
                "(the maximum is ${rule.maxPostsPerDay} per 24 h)."
        }
        return reasons
    }

    /** The 24 h window containing [candidate] that holds the most existing publications. */
    private fun busiestWindow(existing: List<Instant>, candidate: Instant): Pair<Instant, List<Instant>>? {
        val sorted = existing.sorted()
        // A busiest window can always be slid to start on a publication (or on the candidate itself).
        val starts = sorted.filter { it <= candidate && candidate < it + WINDOW } + candidate
        return starts.map { start -> start to sorted.filter { it >= start && it < start + WINDOW } }
            .maxByOrNull { it.second.size }
    }

    /** The earliest time after [candidate] that breaks no rule. */
    private fun nextAllowed(rule: CadenceRule, existing: List<Instant>, candidate: Instant): Instant? {
        // A rule changes its answer only where a gap ends or a window lets a publication go.
        val gap = rule.minGapMinutes.minutes
        val candidates = (existing.flatMap { listOf(it + gap, it + WINDOW) } + candidate)
            .filter { it > candidate }
            .distinct()
            .sorted()
        return candidates.firstOrNull { violations(rule, existing, it).isEmpty() }
    }

}
