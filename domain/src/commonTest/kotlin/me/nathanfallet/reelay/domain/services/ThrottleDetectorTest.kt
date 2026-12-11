package me.nathanfallet.reelay.domain.services

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThrottleDetectorTest {

    @Test
    fun `under the threshold at H+2 is low`() {
        assertTrue(ThrottleDetector.isLowEarly(9, 10))
        assertFalse(ThrottleDetector.isLowEarly(10, 10))
    }

    @Test
    fun `a streak is throttled only when every post is under the median divided`() {
        val baseline = listOf(800L, 1000, 1200, 5000)
        assertEquals(1100.0, ThrottleDetector.streakBelowMedian(listOf(50, 80, 100), baseline, 10))
        assertNull(ThrottleDetector.streakBelowMedian(listOf(50, 200, 100), baseline, 10))
    }

    @Test
    fun `too little history says nothing`() {
        assertNull(ThrottleDetector.streakBelowMedian(listOf(1, 1, 1), listOf(1000L, 1000), 10))
        assertNull(ThrottleDetector.streakBelowMedian(listOf(0, 0, 0), listOf(0L, 0, 0), 10))
    }

}
