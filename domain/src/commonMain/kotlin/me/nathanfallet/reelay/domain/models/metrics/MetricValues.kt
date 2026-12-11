package me.nathanfallet.reelay.domain.models.metrics

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * One reading of a publication's metrics in reelay's normalized format. A metric the platform does not
 * give is **null, never 0**: "no data" and "nobody watched" are different answers.
 *
 * [completionRate] and [skipRate] are fractions (0..1). [trafficSources] maps a normalized source name
 * (`FOR_YOU`, `FOLLOWING`, `PROFILE`, `SEARCH`, `SHORTS_FEED`, `EXTERNAL`, `OTHER`, or the platform's own
 * name) to its share of views. [raw] keeps the platform's answer as received, for later re-reading.
 */
@Serializable
data class MetricValues(
    val views: Long? = null,
    val engagedViews: Long? = null,
    val reach: Long? = null,
    val likes: Long? = null,
    val comments: Long? = null,
    val shares: Long? = null,
    val saves: Long? = null,
    val reposts: Long? = null,
    val followsGained: Long? = null,
    val profileVisits: Long? = null,
    val linkClicks: Long? = null,
    val totalWatchTimeSeconds: Double? = null,
    val averageWatchTimeSeconds: Double? = null,
    val completionRate: Double? = null,
    val skipRate: Double? = null,
    val trafficSources: Map<String, Double>? = null,
    val raw: String? = null,
) {
    /** Likes + comments + shares + saves, null when none of them is known. */
    val interactions: Long?
        get() = listOf(likes, comments, shares, saves).filterNotNull().takeIf { it.isNotEmpty() }?.sum()
}

/** A dated reading of one publication's metrics. History is append-only: a new reading never overwrites one. */
@Serializable
data class MetricSnapshot(
    val id: Long,
    val publicationId: Long,
    val capturedAt: Instant,
    /** Minutes since the publication went live, null when its live time is unknown. */
    val ageMinutes: Long?,
    /** The schedule checkpoint this reading was taken for (`H1`, `H2`, `D7`, `W3`…), null for an on-demand one. */
    val checkpoint: String?,
    val values: MetricValues,
)
