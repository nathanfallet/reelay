package me.nathanfallet.reelay.api.responses.publications

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.api.responses.metrics.SnapshotResponse
import kotlin.time.Instant

/**
 * A post on one account. [method] is API_DIRECT, INBOX_DRAFT, MANUAL or IMPORTED; [state] SCHEDULED, QUEUED,
 * PUBLISHING, AWAITING_CREATOR, PUBLISHED, FAILED or CANCELLED ([error] says why it failed).
 */
@Serializable
data class PublicationResponse(
    val id: Long,
    val postId: Long,
    val accountId: Long,
    val platform: String,
    val method: String,
    val state: String,
    val scheduledAt: Instant,
    val remoteId: String?,
    val remoteUrl: String?,
    val publishedAt: Instant?,
    val error: String?,
    val attempts: Int,
    val snapshotCount: Int,
    val nextSnapshotAt: Instant?,
    /** When the comments are read next (null: not read any more). */
    val nextCommentsPollAt: Instant? = null,
    /** The last successful read of the comments. */
    val commentsPolledAt: Instant? = null,
    /** Why the latest read of the comments failed; null once one works. */
    val commentsError: String? = null,
)

/** A publication with its post's caption, its account and its latest reading ([atAge]: when compared). */
@Serializable
data class PublicationStatsResponse(
    val publication: PublicationResponse,
    val caption: String?,
    val username: String?,
    val latest: SnapshotResponse?,
    val atAge: SnapshotResponse? = null,
)

@Serializable
data class PublicationStatsListResponse(val publications: List<PublicationStatsResponse>)

/** How a publication method performs, at the compared age. */
@Serializable
data class MethodSummaryResponse(
    val method: String,
    val publications: Int,
    val medianViews: Double?,
    val medianReach: Double?,
)

/** Publications compared at the same age ([ageHours] after going live). */
@Serializable
data class ComparisonResponse(
    val ageHours: Int,
    val publications: List<PublicationStatsResponse>,
    val byMethod: List<MethodSummaryResponse>,
)
