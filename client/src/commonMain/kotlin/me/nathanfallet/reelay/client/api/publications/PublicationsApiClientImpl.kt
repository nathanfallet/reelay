package me.nathanfallet.reelay.client.api.publications

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import me.nathanfallet.reelay.api.resources.publications.AccountsStatsApi
import me.nathanfallet.reelay.api.resources.publications.CompareStatsApi
import me.nathanfallet.reelay.api.resources.publications.PostsStatsApi
import me.nathanfallet.reelay.api.resources.publications.PublicationsApi
import me.nathanfallet.reelay.api.resources.publications.TopStatsApi
import me.nathanfallet.reelay.api.responses.metrics.RetentionCurveResponse
import me.nathanfallet.reelay.api.responses.metrics.RetentionCurvesResponse
import me.nathanfallet.reelay.api.responses.metrics.SnapshotResponse
import me.nathanfallet.reelay.api.responses.metrics.SnapshotsResponse
import me.nathanfallet.reelay.api.responses.publications.AccountsOverviewResponse
import me.nathanfallet.reelay.api.responses.publications.ComparisonResponse
import me.nathanfallet.reelay.api.responses.publications.PostPerformanceListResponse
import me.nathanfallet.reelay.api.responses.publications.ViewsCurveResponse
import kotlin.time.Instant
import me.nathanfallet.reelay.api.responses.publications.PublicationResponse
import me.nathanfallet.reelay.api.responses.publications.PublicationStatsListResponse

/** [PublicationsApiClient] backed by the shared Ktor [HttpClient]. */
class PublicationsApiClientImpl(
    private val client: HttpClient,
) : PublicationsApiClient {

    private fun publication(id: Long) = PublicationsApi.Id(id = id)

    override suspend fun getAll(states: List<String>?, accountId: Long?, platform: String?, limit: Int): PublicationStatsListResponse =
        client.get(PublicationsApi(states?.joinToString(","), accountId, platform, limit)).body()

    override suspend fun metrics(id: Long): SnapshotsResponse = client.get(PublicationsApi.Id.Metrics(publication(id))).body()

    override suspend fun refreshMetrics(id: Long): SnapshotResponse = client.post(PublicationsApi.Id.Metrics(publication(id))).body()

    override suspend fun retention(id: Long): RetentionCurvesResponse = client.get(PublicationsApi.Id.Retention(publication(id))).body()

    override suspend fun refreshRetention(id: Long): RetentionCurveResponse = client.post(PublicationsApi.Id.Retention(publication(id))).body()

    override suspend fun retry(id: Long): PublicationResponse = client.post(PublicationsApi.Id.Retry(publication(id))).body()

    override suspend fun top(accountId: Long?, platform: String?, days: Int, limit: Int): PublicationStatsListResponse =
        client.get(TopStatsApi(accountId, platform, days, limit)).body()

    override suspend fun curve(id: Long): ViewsCurveResponse =
        client.get(PublicationsApi.Id.Curve(PublicationsApi.Id(id = id))).body()

    override suspend fun accountsOverview(days: Int): AccountsOverviewResponse =
        client.get(AccountsStatsApi(days)).body()

    override suspend fun postsPerformance(
        accountId: Long?, since: Instant?, until: Instant?, trialOnly: Boolean, limit: Int,
    ): PostPerformanceListResponse =
        client.get(PostsStatsApi(accountId, since?.toString(), until?.toString(), trialOnly, limit)).body()

    override suspend fun compare(publicationIds: List<Long>?, accountId: Long?, platform: String?, ageHours: Int): ComparisonResponse =
        client.get(CompareStatsApi(publicationIds?.joinToString(","), accountId, platform, ageHours)).body()

}
