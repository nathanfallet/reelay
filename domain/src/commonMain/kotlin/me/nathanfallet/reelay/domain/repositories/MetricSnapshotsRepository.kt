package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import kotlin.time.Instant

/** The append-only metric history. */
interface MetricSnapshotsRepository {

    suspend fun create(
        publicationId: Long,
        capturedAt: Instant,
        ageMinutes: Long?,
        checkpoint: String?,
        values: MetricValues,
    ): MetricSnapshot

    /** A publication's snapshots, oldest first. */
    suspend fun listByPublication(publicationId: Long): List<MetricSnapshot>

    /** The snapshots of each publication in [publicationIds], oldest first. */
    suspend fun listByPublications(publicationIds: Collection<Long>): Map<Long, List<MetricSnapshot>>

    /** The latest snapshot of each publication in [publicationIds]. */
    suspend fun latestByPublications(publicationIds: Collection<Long>): Map<Long, MetricSnapshot>

}
