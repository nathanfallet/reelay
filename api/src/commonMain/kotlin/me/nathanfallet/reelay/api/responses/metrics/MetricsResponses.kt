package me.nathanfallet.reelay.api.responses.metrics

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Metric values. Null always means "the platform does not give it (yet)", never 0. Watch times are in
 * seconds; [completionRate] and [skipRate] are fractions (0–1); [trafficSources] are shares by source.
 */
@Serializable
data class MetricValuesResponse(
    val views: Long? = null,
    val engagedViews: Long? = null,
    val reach: Long? = null,
    val likes: Long? = null,
    val comments: Long? = null,
    val shares: Long? = null,
    val saves: Long? = null,
    val reposts: Long? = null,
    val interactions: Long? = null,
    val followsGained: Long? = null,
    val profileVisits: Long? = null,
    val linkClicks: Long? = null,
    val totalWatchTimeSeconds: Double? = null,
    val averageWatchTimeSeconds: Double? = null,
    val completionRate: Double? = null,
    val skipRate: Double? = null,
    val trafficSources: Map<String, Double>? = null,
)

/** One reading of a publication's metrics, [ageMinutes] after it went live ([checkpoint]: H1, H2… W3). */
@Serializable
data class SnapshotResponse(
    val id: Long,
    val capturedAt: Instant,
    val ageMinutes: Long?,
    val checkpoint: String?,
    val values: MetricValuesResponse,
)

@Serializable
data class SnapshotsResponse(val snapshots: List<SnapshotResponse>)

/** A point of a retention curve: [seconds] into the video ([fraction] of it), [percent] of viewers still watching. */
@Serializable
data class RetentionPointResponse(val seconds: Double, val fraction: Double, val percent: Double)

/**
 * A retention curve read from the platform's API (YouTube only: Instagram and TikTok expose none).
 * [points] has 100 points evenly spread over the video, comparable between videos of any length;
 * [percent] can exceed 100 when viewers rewatch.
 */
@Serializable
data class RetentionCurveResponse(
    val id: Long,
    val publicationId: Long,
    val source: String,
    val durationSeconds: Double,
    val capturedAt: Instant,
    val points: List<RetentionPointResponse>,
)

@Serializable
data class RetentionCurvesResponse(val curves: List<RetentionCurveResponse>)
