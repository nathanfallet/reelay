package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot

/** Queues the account readings that are due (every few hours per account). Returns how many. */
interface DispatchDueAccountSnapshotsUseCase {
    suspend operator fun invoke(): Int
}

/**
 * Reads an account's followers, following and posts count, and stores the reading. Null when the
 * account is unknown or the platform refused (the next try is scheduled either way).
 */
interface CaptureAccountSnapshotUseCase {
    suspend operator fun invoke(accountId: Long): AccountSnapshot?
}

/** An account's readings over the last [days] days, oldest first. */
interface ListAccountSnapshotsUseCase {
    suspend operator fun invoke(accountId: Long, days: Int = 90): List<AccountSnapshot>
}
