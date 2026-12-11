package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot

/** A publication's metric history, oldest first (empty when unknown). */
interface GetPublicationMetricsUseCase {

    suspend operator fun invoke(publicationId: Long): List<MetricSnapshot>

}
