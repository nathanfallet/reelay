package me.nathanfallet.reelay.domain.services

/**
 * The throttle rules as pure arithmetic, so they can be tested on their own. Platforms throttle an
 * account silently: the app says "no problem" while new posts stay near zero views.
 */
object ThrottleDetector {

    /** A publication under [threshold] views at H+2 or later looks held back. */
    fun isLowEarly(views: Long, threshold: Int): Boolean = views < threshold

    /**
     * Whether every view count of [streak] sits under the median of [baseline] divided by [divisor].
     * Null when the baseline is too small to say ([minBaseline] values at least) or its median is 0.
     */
    fun streakBelowMedian(streak: List<Long>, baseline: List<Long>, divisor: Int, minBaseline: Int = 3): Double? {
        if (streak.isEmpty() || divisor <= 0 || baseline.size < minBaseline) return null
        val median = median(baseline)
        if (median <= 0.0) return null
        return if (streak.all { it < median / divisor }) median else null
    }

    fun median(values: List<Long>): Double {
        val sorted = values.sorted()
        return if (sorted.size % 2 == 1) sorted[sorted.size / 2].toDouble()
        else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
    }

}
