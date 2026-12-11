package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot

/**
 * Reads a live publication's metrics from its platform and appends them to its history.
 *
 * As the scheduled snapshot job ([scheduled] true), it also plans the next reading. A late reading
 * (reelay was down) is labelled by the actual age of the publication and the schedule resumes at the
 * next checkpoint still ahead. On demand ([scheduled] false), the schedule is left alone.
 * Platform failures never escape the scheduled job: they only move the next attempt.
 */
interface CaptureSnapshotUseCase {

    suspend operator fun invoke(publicationId: Long, scheduled: Boolean = true): MetricSnapshot?

}
