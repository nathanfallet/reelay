package me.nathanfallet.reelay.client.api.publications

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

/** Publications, their metrics and the comparisons. */
interface PublicationsApiClient {
    suspend fun getAll(states: List<String>? = null, accountId: Long? = null, platform: String? = null, limit: Int = 50): PublicationStatsListResponse
    suspend fun metrics(id: Long): SnapshotsResponse
    suspend fun refreshMetrics(id: Long): SnapshotResponse
    suspend fun retention(id: Long): RetentionCurvesResponse
    suspend fun refreshRetention(id: Long): RetentionCurveResponse
    suspend fun retry(id: Long): PublicationResponse
    suspend fun top(accountId: Long? = null, platform: String? = null, days: Int = 30, limit: Int = 10): PublicationStatsListResponse
    /** The views by age of a publication against its account's median curve. */
    suspend fun curve(id: Long): ViewsCurveResponse

    /** Every connected account at a glance, with its last [days] UTC days. */
    suspend fun accountsOverview(days: Int = 14): AccountsOverviewResponse

    /** Live posts with their views at equal ages against their account's median. */
    suspend fun postsPerformance(
        accountId: Long? = null, since: Instant? = null, until: Instant? = null, trialOnly: Boolean = false, limit: Int = 200,
    ): PostPerformanceListResponse

    suspend fun compare(publicationIds: List<Long>? = null, accountId: Long? = null, platform: String? = null, ageHours: Int = 24): ComparisonResponse
}
