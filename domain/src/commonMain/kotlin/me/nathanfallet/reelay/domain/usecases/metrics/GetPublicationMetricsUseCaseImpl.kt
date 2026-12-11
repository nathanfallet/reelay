package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.repositories.MetricSnapshotsRepository

class GetPublicationMetricsUseCaseImpl(
    private val metricSnapshotsRepository: MetricSnapshotsRepository,
) : GetPublicationMetricsUseCase {

    override suspend fun invoke(publicationId: Long): List<MetricSnapshot> =
        metricSnapshotsRepository.listByPublication(publicationId)

}
