package me.nathanfallet.reelay.domain.models.watch

import kotlin.time.Instant

/**
 * A watched post against its account's usual, at equal age: its views at [comparedAtHours] (its age at
 * the latest reading, capped at a week) over the median of the account's 10 previous posts at that age.
 */
data class WatchedVideoStats(
    val video: WatchedVideo,
    val username: String,
    val niche: String?,
    /** Latest reading. */
    val views: Long?,
    val likes: Long?,
    val comments: Long?,
    val capturedAt: Instant?,
    /** Age in hours at the latest reading. */
    val ageHours: Double?,
    val comparedAtHours: Int?,
    val comparedViews: Long?,
    val accountMedian: Long?,
    /** [comparedViews] ÷ [accountMedian]: 3.0 means three times the account's usual. */
    val medianMultiple: Double?,
    /** Likes and comments in % of views. */
    val likeRate: Double?,
    val commentRate: Double?,
)

/** A watched account at a glance. */
data class WatchedAccountSummary(
    val account: WatchedAccount,
    val followers: Long?,
    val followersGained7d: Long?,
    val videosTracked: Int,
    /** Median views after a week of its 10 latest posts that are a week old. */
    val medianViews: Long?,
    /** The same median over the 10 posts before those: a big gap is a change of format or of reach. */
    val previousMedianViews: Long?,
    /** [medianViews] ÷ [previousMedianViews]; under 0.5 or over 2 is a median break. */
    val medianShift: Double?,
    /** Posts of the last 30 days at 3× its median and more, and under half of it. */
    val outliers30d: Int,
    val flops30d: Int,
)

/** A watched account with its followers over time and its posts, newest first. */
data class WatchedAccountDetail(
    val summary: WatchedAccountSummary,
    val readings: List<WatchedAccountReading>,
    val videos: List<WatchedVideoStats>,
)

/** What a group of posts (the winners, the flops) has in common, in numbers. */
data class GroupProfile(
    val count: Int,
    val medianViews: Long?,
    val medianMultiple: Double?,
    val medianCaptionLength: Int?,
    val medianLikeRate: Double?,
    val medianCommentRate: Double?,
    /** Publication hours (UTC) from the most to the least frequent. */
    val hoursUtc: List<Int>,
    /** Posts per media type (VIDEO, CAROUSEL_ALBUM, IMAGE). */
    val mediaTypes: Map<String, Int>,
)

/** The posts to look at, the winners against the flops. */
data class OutlierReport(
    /** Posts at [minMultiple]× their account's median and more, highest first. */
    val outliers: List<WatchedVideoStats>,
    /** Posts under half their account's median, lowest first. */
    val flops: List<WatchedVideoStats>,
    val minMultiple: Double,
    val winners: GroupProfile,
    val losers: GroupProfile,
)

/** One watched post with all its readings. */
data class WatchedVideoTimeline(
    val stats: WatchedVideoStats,
    val readings: List<WatchedVideoReading>,
)
