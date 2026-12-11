package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.alerts.Alert
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.alerts.AlertPayload
import kotlin.time.Instant

/** The alerts raised for the humans. */
interface AlertsRepository {

    suspend fun create(payload: AlertPayload, createdAt: Instant): Alert

    /** Newest first; only the unacknowledged ones unless [includeAcknowledged]. */
    suspend fun list(accountId: Long?, includeAcknowledged: Boolean, limit: Int): List<Alert>

    /** Whether an alert of [kind] already exists for this account (and publication) since [since]. */
    suspend fun exists(accountId: Long, publicationId: Long?, kind: AlertKind, since: Instant): Boolean

    suspend fun acknowledge(id: Long, at: Instant): Alert?

}
