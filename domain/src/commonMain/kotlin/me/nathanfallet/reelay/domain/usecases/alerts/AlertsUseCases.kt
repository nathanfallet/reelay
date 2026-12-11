package me.nathanfallet.reelay.domain.usecases.alerts

import me.nathanfallet.reelay.domain.models.alerts.Alert
import me.nathanfallet.reelay.domain.repositories.AlertsRepository
import kotlin.time.Clock

/** The alerts, newest first: the open ones, or all of them. */
interface ListAlertsUseCase {
    suspend operator fun invoke(accountId: Long? = null, includeAcknowledged: Boolean = false, limit: Int = 50): List<Alert>
}

/** Marks an alert as seen. Null when unknown. */
interface AcknowledgeAlertUseCase {
    suspend operator fun invoke(id: Long): Alert?
}

class ListAlertsUseCaseImpl(
    private val alertsRepository: AlertsRepository,
) : ListAlertsUseCase {
    override suspend fun invoke(accountId: Long?, includeAcknowledged: Boolean, limit: Int) =
        alertsRepository.list(accountId, includeAcknowledged, limit)
}

class AcknowledgeAlertUseCaseImpl(
    private val alertsRepository: AlertsRepository,
    private val clock: Clock = Clock.System,
) : AcknowledgeAlertUseCase {
    override suspend fun invoke(id: Long) = alertsRepository.acknowledge(id, clock.now())
}
