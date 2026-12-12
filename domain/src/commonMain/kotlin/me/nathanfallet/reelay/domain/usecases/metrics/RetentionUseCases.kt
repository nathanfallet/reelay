package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve

/** A publication's retention curves, newest first (every reading is kept). */
interface ListRetentionCurvesUseCase {
    suspend operator fun invoke(publicationId: Long): List<RetentionCurve>
}

/**
 * Reads a live publication's retention curve from the platform, where it declares the capability
 * (YouTube). Null when the platform has no curve yet (too few views, too recent).
 */
interface CaptureRetentionUseCase {
    suspend operator fun invoke(publicationId: Long): RetentionCurve?
}
