package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.platforms.PlatformInfo

/** The connected accounts. */
interface ListAccountsUseCase {
    suspend operator fun invoke(): List<Account>
}

/** One account, null when unknown. */
interface GetAccountUseCase {
    suspend operator fun invoke(id: Long): Account?
}

/**
 * Sets an account's own cadence rule (max posts per 24 h, min gap in minutes); null values fall back
 * to the defaults of the settings. Null for an unknown account.
 */
interface UpdateAccountCadenceUseCase {
    suspend operator fun invoke(id: Long, maxPostsPerDay: Int?, minGapMinutes: Int?): Account?
}

/** Removes an account from reelay, with its publications and their history. False when unknown. */
interface DeleteAccountUseCase {
    suspend operator fun invoke(id: Long): Boolean
}

/** Every supported platform: configured or not, and what it can do. */
interface ListPlatformsUseCase {
    suspend operator fun invoke(): List<PlatformInfo>
}
