package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.alerts.Alert
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object Alerts : LongIdTable() {

    val accountId = reference("account_id", Accounts, onDelete = ReferenceOption.CASCADE)
    val publicationId = reference("publication_id", Publications, onDelete = ReferenceOption.CASCADE).nullable()
    val kind = enumerationByName("kind", 30, AlertKind::class)
    val message = text("message")
    val createdAt = timestamp("created_at")
    val acknowledgedAt = timestamp("acknowledged_at").nullable()

    init {
        index(false, accountId, createdAt)
    }

    fun toAlert(row: ResultRow) = Alert(
        id = row[id].value,
        accountId = row[accountId].value,
        publicationId = row[publicationId]?.value,
        kind = row[kind],
        message = row[message],
        createdAt = row[createdAt],
        acknowledgedAt = row[acknowledgedAt],
    )

}
