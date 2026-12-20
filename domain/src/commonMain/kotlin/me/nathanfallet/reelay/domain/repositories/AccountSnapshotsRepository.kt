package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import kotlin.time.Instant

/** The dated readings of the accounts (followers, following, posts). */
interface AccountSnapshotsRepository {

    suspend fun create(accountId: Long, capturedAt: Instant, stats: AccountStats): AccountSnapshot

    /** The account's readings captured at or after [since] (all when null), oldest first. */
    suspend fun listByAccount(accountId: Long, since: Instant?): List<AccountSnapshot>

    /** The latest reading of each account that has one. */
    suspend fun latestByAccounts(accountIds: Collection<Long>): Map<Long, AccountSnapshot>

}
