package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.metrics.RetentionPoint
import me.nathanfallet.reelay.domain.models.metrics.RetentionSource
import kotlin.time.Instant

/** The retention curves (several per publication: each API reading or import is kept). */
interface RetentionCurvesRepository {

    suspend fun create(
        publicationId: Long,
        source: RetentionSource,
        durationSeconds: Double,
        points: List<RetentionPoint>,
        rawPoints: List<RetentionPoint>,
        note: String?,
        capturedAt: Instant,
    ): RetentionCurve

    /** A publication's curves, newest first. */
    suspend fun listByPublication(publicationId: Long): List<RetentionCurve>

}
