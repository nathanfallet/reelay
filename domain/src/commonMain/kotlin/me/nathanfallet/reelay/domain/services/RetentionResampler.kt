package me.nathanfallet.reelay.domain.services

import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.metrics.RetentionPoint

/**
 * Turns a retention curve as a source gives it (YouTube's elapsed-time ratios) into
 * the normalized form: [RetentionCurve.POINTS] points evenly spread from 0 to 1 of the video, by
 * linear interpolation. Values are kept as given, above 100 % included (a looping short is rewatched).
 */
object RetentionResampler {

    fun resample(raw: List<RetentionPoint>, durationSeconds: Double): List<RetentionPoint> {
        val points = raw
            .filter { it.fraction in 0.0..1.0 && it.percent >= 0 && it.percent.isFinite() }
            .sortedBy { it.fraction }
            .distinctBy { it.fraction }
        require(points.size >= 2) { "A retention curve needs at least two points." }
        val last = RetentionCurve.POINTS - 1
        return (0..last).map { index ->
            val fraction = index.toDouble() / last
            RetentionPoint(seconds = fraction * durationSeconds, fraction = fraction, percent = percentAt(points, fraction))
        }
    }

    private fun percentAt(points: List<RetentionPoint>, fraction: Double): Double {
        if (fraction <= points.first().fraction) return points.first().percent
        if (fraction >= points.last().fraction) return points.last().percent
        val after = points.indexOfFirst { it.fraction >= fraction }
        val a = points[after - 1]
        val b = points[after]
        val t = (fraction - a.fraction) / (b.fraction - a.fraction)
        return a.percent + t * (b.percent - a.percent)
    }

}
