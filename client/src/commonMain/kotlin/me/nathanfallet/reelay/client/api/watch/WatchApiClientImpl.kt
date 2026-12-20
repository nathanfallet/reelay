package me.nathanfallet.reelay.client.api.watch

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import me.nathanfallet.reelay.api.requests.watch.FollowAccountRequest
import me.nathanfallet.reelay.api.resources.watch.OutliersApi
import me.nathanfallet.reelay.api.resources.watch.WatchedAccountsApi
import me.nathanfallet.reelay.api.resources.watch.WatchedVideoApi
import me.nathanfallet.reelay.api.responses.watch.OutlierReportResponse
import me.nathanfallet.reelay.api.responses.watch.WatchedAccountDetailResponse
import me.nathanfallet.reelay.api.responses.watch.WatchedAccountsResponse
import me.nathanfallet.reelay.api.responses.watch.WatchedVideoTimelineResponse

/** [WatchApiClient] backed by the shared Ktor [HttpClient]. */
class WatchApiClientImpl(
    private val client: HttpClient,
) : WatchApiClient {

    override suspend fun getAll(): WatchedAccountsResponse = client.get(WatchedAccountsApi()).body()

    override suspend fun follow(request: FollowAccountRequest): WatchedAccountDetailResponse = client
        .post(WatchedAccountsApi()) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

    override suspend fun get(id: Long, days: Int): WatchedAccountDetailResponse =
        client.get(WatchedAccountsApi.Id(id = id, days = days)).body()

    override suspend fun read(id: Long): WatchedAccountDetailResponse =
        client.post(WatchedAccountsApi.Id.Read(WatchedAccountsApi.Id(id = id))).body()

    override suspend fun unfollow(id: Long) {
        client.delete(WatchedAccountsApi.Id(id = id))
    }

    override suspend fun outliers(minMultiple: Double, days: Int, niche: String?, accountId: Long?, limit: Int): OutlierReportResponse =
        client.get(OutliersApi(minMultiple, days, niche, accountId, limit)).body()

    override suspend fun video(url: String): WatchedVideoTimelineResponse = client.get(WatchedVideoApi(url)).body()

}
