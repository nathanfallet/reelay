package me.nathanfallet.reelay.client.api.accounts

import me.nathanfallet.reelay.api.requests.accounts.UpdateCadenceRequest
import me.nathanfallet.reelay.api.responses.accounts.AccountResponse
import me.nathanfallet.reelay.api.responses.accounts.AccountSnapshotsResponse
import me.nathanfallet.reelay.api.responses.accounts.AccountsResponse
import me.nathanfallet.reelay.api.responses.accounts.CadenceVerdictResponse
import me.nathanfallet.reelay.api.responses.accounts.PlatformsResponse
import kotlin.time.Instant

/** The platforms, connected accounts and their cadence. */
interface AccountsApiClient {
    suspend fun platforms(): PlatformsResponse
    suspend fun getAll(): AccountsResponse
    suspend fun get(id: Long): AccountResponse
    suspend fun updateCadence(id: Long, request: UpdateCadenceRequest): AccountResponse
    suspend fun delete(id: Long)

    /** Queues the import of the posts already live on the account. */
    suspend fun importPublished(id: Long)

    /** The account's readings (followers, following, posts) over the last [days] days, oldest first. */
    suspend fun snapshots(id: Long, days: Int = 90): AccountSnapshotsResponse
    suspend fun checkCadence(accountId: Long, at: Instant? = null): CadenceVerdictResponse
}
