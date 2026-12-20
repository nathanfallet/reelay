package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.repositories.AccountSnapshotsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.AccountSnapshots
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.time.Instant

class AccountSnapshotsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : AccountSnapshotsRepository {

    override suspend fun create(accountId: Long, capturedAt: Instant, stats: AccountStats): AccountSnapshot =
        transactionManager.suspendTransaction {
            val id = AccountSnapshots.insertAndGetId {
                it[AccountSnapshots.accountId] = accountId
                it[AccountSnapshots.capturedAt] = capturedAt
                it[followers] = stats.followers
                it[following] = stats.following
                it[mediaCount] = stats.mediaCount
            }.value
            AccountSnapshot(id, accountId, capturedAt, stats)
        }

    override suspend fun listByAccount(accountId: Long, since: Instant?): List<AccountSnapshot> =
        transactionManager.suspendTransaction {
            AccountSnapshots.selectAll()
                .where {
                    (AccountSnapshots.accountId eq accountId) and
                        (if (since == null) Op.TRUE else AccountSnapshots.capturedAt greaterEq since)
                }
                .orderBy(AccountSnapshots.capturedAt to SortOrder.ASC)
                .map { AccountSnapshots.toAccountSnapshot(it) }
        }

    override suspend fun latestByAccounts(accountIds: Collection<Long>): Map<Long, AccountSnapshot> =
        if (accountIds.isEmpty()) emptyMap() else transactionManager.suspendTransaction {
            // A handful of accounts, a few readings a day each: the latest per account is read in code.
            accountIds.mapNotNull { accountId ->
                AccountSnapshots.selectAll()
                    .where { AccountSnapshots.accountId eq accountId }
                    .orderBy(AccountSnapshots.capturedAt to SortOrder.DESC)
                    .limit(1)
                    .map { AccountSnapshots.toAccountSnapshot(it) }
                    .firstOrNull()
            }.associateBy { it.accountId }
        }

}
