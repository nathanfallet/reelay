package me.nathanfallet.reelay.domain.models.metrics

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * When the metrics of a live publication are read: H+1, H+2, H+6, H+24, D+3, D+7, then every week
 * until the publication is older than the configured maximum age. Each reading is kept (history is
 * append-only), so the growth of a post can be drawn and compared at the same age.
 */
object SnapshotSchedule {

    private val FIXED: List<Pair<String, Duration>> = listOf(
        "H1" to 1.hours,
        "H2" to 2.hours,
        "H6" to 6.hours,
        "H24" to 24.hours,
        "D3" to 3.days,
        "D7" to 7.days,
    )

    /** The age of the reading number [index] (0-based), and its label. */
    fun checkpoint(index: Int): Pair<String, Duration> =
        FIXED.getOrNull(index) ?: run {
            val week = index - FIXED.size + 2
            "W$week" to (week * 7).days
        }

    /** When reading number [index] is due, or null once past [maxAgeDays]. */
    fun dueAt(publishedAt: Instant, index: Int, maxAgeDays: Int): Instant? {
        val (_, age) = checkpoint(index)
        return if (age > maxAgeDays.days) null else publishedAt + age
    }

    /** The label of a reading taken at [age] (the latest checkpoint reached). */
    fun labelFor(age: Duration): String? {
        var label: String? = null
        var index = 0
        while (true) {
            val (name, at) = checkpoint(index)
            if (at > age) return label
            label = name
            index++
        }
    }

}
