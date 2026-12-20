package me.nathanfallet.reelay.client.api.accounts

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import me.nathanfallet.reelay.api.requests.accounts.UpdateCadenceRequest
import me.nathanfallet.reelay.api.resources.accounts.AccountsApi
import me.nathanfallet.reelay.api.resources.accounts.CadenceApi
import me.nathanfallet.reelay.api.resources.accounts.PlatformsApi
import me.nathanfallet.reelay.api.responses.accounts.AccountResponse
import me.nathanfallet.reelay.api.responses.accounts.AccountSnapshotsResponse
import me.nathanfallet.reelay.api.responses.accounts.AccountsResponse
import me.nathanfallet.reelay.api.responses.accounts.CadenceVerdictResponse
import me.nathanfallet.reelay.api.responses.accounts.PlatformsResponse
import kotlin.time.Instant

/** [AccountsApiClient] backed by the shared Ktor [HttpClient]. */
class AccountsApiClientImpl(
    private val client: HttpClient,
) : AccountsApiClient {

    override suspend fun platforms(): PlatformsResponse = client.get(PlatformsApi()).body()

    override suspend fun getAll(): AccountsResponse = client.get(AccountsApi()).body()

    override suspend fun get(id: Long): AccountResponse = client.get(AccountsApi.Id(id = id)).body()

    override suspend fun updateCadence(id: Long, request: UpdateCadenceRequest): AccountResponse = client
        .put(AccountsApi.Id.Cadence(AccountsApi.Id(id = id))) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

    override suspend fun delete(id: Long) {
        client.delete(AccountsApi.Id(id = id))
    }

    override suspend fun importPublished(id: Long) {
        client.post(AccountsApi.Id.Import(AccountsApi.Id(id = id)))
    }

    override suspend fun snapshots(id: Long, days: Int): AccountSnapshotsResponse =
        client.get(AccountsApi.Id.Snapshots(AccountsApi.Id(id = id), days)).body()

    override suspend fun checkCadence(accountId: Long, at: Instant?): CadenceVerdictResponse =
        client.get(CadenceApi(accountId, at?.toString())).body()

}
