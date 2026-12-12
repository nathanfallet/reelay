package me.nathanfallet.reelay.client.api.publications

import me.nathanfallet.reelay.api.responses.metrics.RetentionCurveResponse
import me.nathanfallet.reelay.api.responses.metrics.RetentionCurvesResponse
import me.nathanfallet.reelay.api.responses.metrics.SnapshotResponse
import me.nathanfallet.reelay.api.responses.metrics.SnapshotsResponse
import me.nathanfallet.reelay.api.responses.publications.ComparisonResponse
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
    suspend fun compare(publicationIds: List<Long>? = null, accountId: Long? = null, platform: String? = null, ageHours: Int = 24): ComparisonResponse
}
