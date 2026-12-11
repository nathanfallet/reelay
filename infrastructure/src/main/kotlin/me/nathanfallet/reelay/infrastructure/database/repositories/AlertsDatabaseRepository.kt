package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.alerts.Alert
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.alerts.AlertPayload
import me.nathanfallet.reelay.domain.repositories.AlertsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.Alerts
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant

class AlertsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : AlertsRepository {

    override suspend fun create(payload: AlertPayload, createdAt: Instant): Alert =
        transactionManager.suspendTransaction {
            val id = Alerts.insertAndGetId {
                it[accountId] = payload.accountId
                it[publicationId] = payload.publicationId
                it[kind] = payload.kind
                it[message] = payload.message
                it[Alerts.createdAt] = createdAt
            }.value
            Alert(id, payload.accountId, payload.publicationId, payload.kind, payload.message, createdAt, null)
        }

    override suspend fun list(accountId: Long?, includeAcknowledged: Boolean, limit: Int): List<Alert> =
        transactionManager.suspendTransaction {
            Alerts.selectAll()
                .where {
                    var condition: Op<Boolean> = Op.TRUE
                    if (accountId != null) condition = condition and (Alerts.accountId eq accountId)
                    if (!includeAcknowledged) condition = condition and Alerts.acknowledgedAt.isNull()
                    condition
                }
                .orderBy(Alerts.createdAt to SortOrder.DESC)
                .limit(limit)
                .map { Alerts.toAlert(it) }
        }

    override suspend fun exists(accountId: Long, publicationId: Long?, kind: AlertKind, since: Instant): Boolean =
        transactionManager.suspendTransaction {
            !Alerts.selectAll()
                .where {
                    val base = (Alerts.accountId eq accountId) and (Alerts.kind eq kind) and (Alerts.createdAt greaterEq since)
                    if (publicationId == null) base else base and (Alerts.publicationId eq publicationId)
                }
                .empty()
        }

    override suspend fun acknowledge(id: Long, at: Instant): Alert? =
        transactionManager.suspendTransaction {
            Alerts.update({ Alerts.id eq id }) { it[acknowledgedAt] = at }
            Alerts.selectAll().where { Alerts.id eq id }.map { Alerts.toAlert(it) }.firstOrNull()
        }

}
