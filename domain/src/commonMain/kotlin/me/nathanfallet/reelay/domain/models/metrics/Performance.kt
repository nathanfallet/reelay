package me.nathanfallet.reelay.domain.models.metrics

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.accounts.Account
import kotlin.time.Instant

/**
 * A post's views at one age ([ageHours] after going live), against the median of its account's
 * previous posts at that same age. Null when the post is not that old yet, or the account has too
 * few measured posts for a median.
 */
@Serializable
data class AgeComparison(
    val ageHours: Int,
    val views: Long?,
    val accountMedian: Long?,
    /** [views] ÷ [accountMedian]: 3.0 means three times the account's usual. */
    val multiple: Double?,
)

/** A live publication with its latest reading, its views at equal ages, and its trigger DMs. */
data class PostPerformance(
    val stats: PublicationStats,
    val ageHours: Double?,
    val byAge: List<AgeComparison>,
    val dmsSent: Int,
    val trialReel: Boolean,
) {
    fun at(ageHours: Int) = byAge.firstOrNull { it.ageHours == ageHours }
}

/** One UTC day of an account: views gained by all its posts that day, and its followers. */
@Serializable
data class AccountDay(
    val date: LocalDate,
    val viewsGained: Long,
    /** Followers at the end of the day (now for today), null before the first reading. */
    val followers: Long?,
    val followersGained: Long?,
)

/** An account at a glance: followers, its usual views at 24 h, its outliers, and its recent days. */
data class AccountOverview(
    val account: Account,
    val followers: Long?,
    val followersCapturedAt: Instant?,
    val followersGained7d: Long?,
    /** Median views at 24 h of the account's 10 latest posts that reached 24 h. */
    val medianViews24h: Long?,
    /** Posts of the last 30 days that reached 24 h, and those over 3× the account's median then. */
    val postsMeasured30d: Int,
    val postsOver3x30d: Int,
    val days: List<AccountDay>,
)

/** A point of a views curve: views [ageHours] after the post went live. */
@Serializable
data class CurvePoint(val ageHours: Double, val views: Long)

/** A publication's views over its age, and its account's median curve at the same ages. */
data class ViewsCurve(
    val stats: PublicationStats,
    val points: List<CurvePoint>,
    val accountMedian: List<CurvePoint>,
    /** How many of the account's previous posts the median is taken over. */
    val medianOf: Int,
)
