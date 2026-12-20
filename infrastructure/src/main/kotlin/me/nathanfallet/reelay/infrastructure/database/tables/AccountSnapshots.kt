package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

/** Append-only account history: one row per reading, nulls where the platform gave nothing. */
object AccountSnapshots : LongIdTable() {

    val accountId = reference("account_id", Accounts, onDelete = ReferenceOption.CASCADE)
    val capturedAt = timestamp("captured_at")
    val followers = long("followers_count").nullable()
    val following = long("following_count").nullable()
    val mediaCount = long("media_count").nullable()

    init {
        index(false, accountId, capturedAt)
    }

    fun toAccountSnapshot(row: ResultRow) = AccountSnapshot(
        id = row[id].value,
        accountId = row[accountId].value,
        capturedAt = row[capturedAt],
        stats = AccountStats(row[followers], row[following], row[mediaCount]),
    )

}
