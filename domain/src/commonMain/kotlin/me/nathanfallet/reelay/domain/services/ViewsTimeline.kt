package me.nathanfallet.reelay.domain.services

import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * A publication's cumulative views over time, from its dated readings: 0 when it goes live, straight
 * lines between two readings. The same reading of the readings as the daily KPI of the content team.
 */
class ViewsTimeline(private val publishedAt: Instant, readings: List<Pair<Instant, Long?>>) {

    private val points: List<Pair<Instant, Double>> =
        listOf(publishedAt to 0.0) + readings
            .mapNotNull { (at, views) -> views?.let { at to it.toDouble() } }
            .filter { it.first > publishedAt }
            .sortedBy { it.first }

    /** Whether any reading has views. */
    val measured get() = points.size > 1

    /** Views at [t], interpolated; after the last reading, the last value (a slight undercount). */
    fun viewsAt(t: Instant): Double {
        if (t <= publishedAt) return 0.0
        var previous = points.first()
        for (point in points.drop(1)) {
            if (point.first >= t) {
                val span = (point.first - previous.first).inWholeMilliseconds.coerceAtLeast(1)
                val into = (t - previous.first).inWholeMilliseconds
                return previous.second + (point.second - previous.second) * into / span
            }
            previous = point
        }
        return previous.second
    }

    /**
     * Views [age] after going live, or null when no reading comes close enough after that age to say:
     * the post is younger, or it was imported long after (its first readings are much later).
     */
    fun viewsAtAge(age: Duration): Long? {
        val t = publishedAt + age
        val next = points.drop(1).firstOrNull { it.first >= t } ?: return null
        if (next.first - t > tolerance(age)) return null
        return viewsAt(t).roundToLong()
    }

    /** The first reading taken at [age] or later, when one exists: a settled count for an old post. */
    fun firstViewsFrom(age: Duration): Long? =
        points.drop(1).firstOrNull { it.first >= publishedAt + age }?.second?.roundToLong()

    /** The readings, as views by age in hours (the curve of a post page). */
    fun byAge(): List<Pair<Double, Long>> =
        points.map { (at, views) -> (at - publishedAt).inWholeMinutes / 60.0 to views.roundToLong() }

    companion object {
        /** A timeline from a publication's metric readings. */
        fun of(publishedAt: Instant, snapshots: List<MetricSnapshot>) =
            ViewsTimeline(publishedAt, snapshots.map { it.capturedAt to it.values.views })

        /** How late the next reading may come after an age: a quarter of it, at least an hour. */
        fun tolerance(age: Duration): Duration = max(age.inWholeMinutes / 4, 60L).minutes

        /** The ages a post is compared at: H+2, H+24 and D+3. */
        val COMPARED_AGES_HOURS = listOf(2, 24, 72)

        /** The ages of a median curve: the reading checkpoints, then every day up to a week. */
        val CURVE_AGES = listOf(1, 2, 6, 12, 24, 48, 72, 96, 120, 144, 168).map { it.hours }
    }

}
