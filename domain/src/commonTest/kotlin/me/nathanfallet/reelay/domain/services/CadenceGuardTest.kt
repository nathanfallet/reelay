package me.nathanfallet.reelay.domain.services

import me.nathanfallet.reelay.domain.models.accounts.CadenceRule
import kotlin.test.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class CadenceGuardTest {

    private val rule = CadenceRule(maxPostsPerDay = 4, minGapMinutes = 90)
    private val t0 = Instant.parse("2026-12-01T08:00:00Z")

    @Test
    fun `a publication that keeps its distance and the daily count is allowed`() {
        val existing = listOf(t0, t0 + 2.hours, t0 + 4.hours)

        val evaluation = CadenceGuard.evaluate(rule, existing, t0 + 6.hours)

        assertTrue(evaluation.allowed)
        assertNull(evaluation.nextAllowedAt)
    }

    @Test
    fun `too close to another publication is refused, and the next slot is the end of the gap`() {
        val evaluation = CadenceGuard.evaluate(rule, listOf(t0), t0 + 30.minutes)

        assertFalse(evaluation.allowed)
        assertTrue(evaluation.reasons.single().contains("30 min away"))
        assertEquals(t0 + 90.minutes, evaluation.nextAllowedAt)
    }

    @Test
    fun `the day is a rolling 24 h window, not a calendar day`() {
        // Four late in the evening; one more just after midnight would make five in a few hours.
        val evening = Instant.parse("2026-12-01T18:00:00Z")
        val existing = listOf(evening, evening + 2.hours, evening + 4.hours, evening + 5.5.hours)

        val evaluation = CadenceGuard.evaluate(rule, existing, evening + 7.5.hours)

        assertFalse(evaluation.allowed)
        assertTrue(evaluation.reasons.single().contains("already 4 publications"))
        // The window frees up 24 h after the first of the four.
        assertEquals(evening + 24.hours, evaluation.nextAllowedAt)
    }

    @Test
    fun `a publication squeezed before a full day counts in the window that follows it`() {
        val existing = listOf(t0 + 2.hours, t0 + 4.hours, t0 + 6.hours, t0 + 8.hours)

        assertFalse(CadenceGuard.evaluate(rule, existing, t0).allowed)
        assertTrue(CadenceGuard.evaluate(rule.copy(maxPostsPerDay = 5), existing, t0).allowed)
    }

    @Test
    fun `both rules are reported at once`() {
        val existing = listOf(t0, t0 + 2.hours, t0 + 4.hours, t0 + 6.hours)

        val evaluation = CadenceGuard.evaluate(rule, existing, t0 + 6.5.hours)

        assertEquals(2, evaluation.reasons.size)
        val next = assertNotNull(evaluation.nextAllowedAt)
        assertTrue(CadenceGuard.evaluate(rule, existing, next).allowed)
    }

}
