package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.platforms.Platform
import kotlin.time.Instant

/** Reads and writes the connected accounts, and their tokens (sealed at rest by the implementation). */
interface AccountsRepository {

    suspend fun list(): List<Account>

    suspend fun get(id: Long): Account?

    suspend fun getByRemoteId(platform: Platform, remoteId: String): Account?

    /**
     * Creates the account, or updates the known one (same platform + remote id) with its new profile
     * and tokens, back to CONNECTED. Reconnecting never creates a duplicate.
     */
    suspend fun upsertConnected(platform: Platform, connected: ConnectedAccount, nextTokenRefreshAt: Instant?): Account

    /** The account's tokens, or null when it has none. */
    suspend fun getTokens(id: Long): AccountTokens?

    suspend fun updateTokens(id: Long, tokens: AccountTokens, nextTokenRefreshAt: Instant?)

    suspend fun updateStatus(id: Long, status: AccountStatus, message: String?)

    /** Sets (or clears, with nulls) the account's own cadence rule. */
    suspend fun updateCadence(id: Long, maxPostsPerDay: Int?, minGapMinutes: Int?): Account?

    /** Connected accounts whose tokens are due for a refresh at [now]. */
    suspend fun listDueForTokenRefresh(now: Instant): List<Account>

    /** Pushes the next refresh time forward (a lease while the refresh job runs). */
    suspend fun setNextTokenRefresh(id: Long, at: Instant?)

    /** Connected accounts whose import is due at [now], or that were never imported. */
    suspend fun listDueForImport(now: Instant): List<Account>

    /** When the account's posts were last imported, null before the first import. */
    suspend fun lastImportAt(id: Long): Instant?

    /** Sets when the import runs next (a lease while the import job runs, or "now" to run it soon). */
    suspend fun setNextImport(id: Long, at: Instant)

    /** Records a finished import at [at] (clearing the last error), and the next one. */
    suspend fun markImported(id: Long, at: Instant, next: Instant)

    /** Records why an import failed, and the next one when it changes. */
    suspend fun markImportFailed(id: Long, error: String, next: Instant?)

    /** Connected accounts whose reading (followers, posts) is due at [now], or that were never read. */
    suspend fun listDueForStats(now: Instant): List<Account>

    /** Sets when the account is read next (a lease while the reading runs). */
    suspend fun setNextStats(id: Long, at: Instant)

    suspend fun delete(id: Long): Boolean

}
