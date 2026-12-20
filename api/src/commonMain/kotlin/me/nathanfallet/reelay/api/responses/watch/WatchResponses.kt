package me.nathanfallet.reelay.api.responses.watch

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class WatchedAccountResponse(
    val id: Long,
    val platform: String,
    val username: String,
    val niche: String?,
    val name: String?,
    val followers: Long?,
    val followersGained7d: Long?,
    val videosTracked: Int,
    /** Median views after a week of the 10 latest posts a week old. */
    val medianViews: Long?,
    val previousMedianViews: Long?,
    /** medianViews ÷ previousMedianViews: under 0.5 or over 2 is a median break (format or reach change). */
    val medianShift: Double?,
    val medianBreak: Boolean,
    val outliers30d: Int,
    val flops30d: Int,
    val lastReadAt: Instant?,
    val nextReadAt: Instant?,
    val lastError: String?,
)

@Serializable
data class WatchedAccountsResponse(val accounts: List<WatchedAccountResponse>)

@Serializable
data class WatchedAccountReadingResponse(val capturedAt: Instant, val followers: Long?, val mediaCount: Long?)

@Serializable
data class WatchedVideoResponse(
    val id: Long,
    val accountId: Long,
    val username: String,
    val niche: String?,
    val remoteId: String,
    val permalink: String?,
    val mediaType: String?,
    val caption: String,
    val publishedAt: Instant,
    val views: Long?,
    val likes: Long?,
    val comments: Long?,
    val capturedAt: Instant?,
    val ageHours: Double?,
    /** The age the post is compared at (its age at the latest reading, capped at a week). */
    val comparedAtHours: Int?,
    val comparedViews: Long?,
    /** The median of the account's 10 previous posts at that same age. */
    val accountMedian: Long?,
    val medianMultiple: Double?,
    /** Likes and comments in % of views. */
    val likeRate: Double?,
    val commentRate: Double?,
)

@Serializable
data class WatchedAccountDetailResponse(
    val account: WatchedAccountResponse,
    val readings: List<WatchedAccountReadingResponse>,
    val videos: List<WatchedVideoResponse>,
)

@Serializable
data class GroupProfileResponse(
    val count: Int,
    val medianViews: Long?,
    val medianMultiple: Double?,
    val medianCaptionLength: Int?,
    val medianLikeRate: Double?,
    val medianCommentRate: Double?,
    val hoursUtc: List<Int>,
    val mediaTypes: Map<String, Int>,
)

@Serializable
data class OutlierReportResponse(
    val minMultiple: Double,
    val outliers: List<WatchedVideoResponse>,
    val flops: List<WatchedVideoResponse>,
    val winners: GroupProfileResponse,
    val losers: GroupProfileResponse,
)

@Serializable
data class WatchedVideoReadingResponse(val capturedAt: Instant, val views: Long?, val likes: Long?, val comments: Long?)

@Serializable
data class WatchedVideoTimelineResponse(val video: WatchedVideoResponse, val readings: List<WatchedVideoReadingResponse>)
