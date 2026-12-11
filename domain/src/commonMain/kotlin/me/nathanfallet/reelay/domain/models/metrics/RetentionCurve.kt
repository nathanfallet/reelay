package me.nathanfallet.reelay.domain.models.metrics

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * How many viewers were still watching along a video. [points] is the normalized form, comparable
 * between videos of any length: [POINTS] points evenly spread over the duration, the first at 100 %.
 * [rawPoints] keep what the source gave, as is.
 */
@Serializable
data class RetentionCurve(
    val id: Long,
    val publicationId: Long,
    val source: RetentionSource,
    val durationSeconds: Double,
    val points: List<RetentionPoint>,
    val rawPoints: List<RetentionPoint>,
    val note: String?,
    val capturedAt: Instant,
) {
    companion object {
        const val POINTS = 100
    }
}

/** A point of a curve: [seconds] into the video, the same as a [fraction] (0..1) of it, and [percent] still watching. */
@Serializable
data class RetentionPoint(
    val seconds: Double,
    val fraction: Double,
    val percent: Double,
)

/** Where a curve comes from. */
@Serializable
enum class RetentionSource {
    /** Read from the platform's API (YouTube Analytics). */
    API,

    /** Imported by hand: points typed in, or read from a screenshot by the vision model. */
    IMPORT,
}
