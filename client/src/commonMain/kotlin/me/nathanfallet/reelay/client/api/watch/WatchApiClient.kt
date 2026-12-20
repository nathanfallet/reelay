package me.nathanfallet.reelay.client.api.watch

import me.nathanfallet.reelay.api.requests.watch.FollowAccountRequest
import me.nathanfallet.reelay.api.responses.watch.OutlierReportResponse
import me.nathanfallet.reelay.api.responses.watch.WatchedAccountDetailResponse
import me.nathanfallet.reelay.api.responses.watch.WatchedAccountsResponse
import me.nathanfallet.reelay.api.responses.watch.WatchedVideoTimelineResponse

/** The account watch: other people's accounts followed for study. */
interface WatchApiClient {

    suspend fun getAll(): WatchedAccountsResponse

    /** Follows an account, read at once: fails when the platform refuses to read it. */
    suspend fun follow(request: FollowAccountRequest): WatchedAccountDetailResponse

    suspend fun get(id: Long, days: Int = 90): WatchedAccountDetailResponse

    suspend fun read(id: Long): WatchedAccountDetailResponse

    suspend fun unfollow(id: Long)

    suspend fun outliers(
        minMultiple: Double = 3.0, days: Int = 30, niche: String? = null, accountId: Long? = null, limit: Int = 50,
    ): OutlierReportResponse

    /** A watched post from its link, shortcode or id. */
    suspend fun video(url: String): WatchedVideoTimelineResponse

}
