package me.nathanfallet.reelay.api.responses.publications

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.api.responses.accounts.AccountResponse
import kotlin.time.Instant

/** A post's views at one age against its account's median at that age (null: not measured). */
@Serializable
data class AgeComparisonResponse(val ageHours: Int, val views: Long?, val accountMedian: Long?, val multiple: Double?)

/** Interactions as a percentage of views (null when a count or the views are missing). */
@Serializable
data class InteractionRatesResponse(val likes: Double?, val comments: Double?, val shares: Double?, val saves: Double?)

/** A live publication with its latest reading, its views at H+2, H+24 and D+3, and its trigger DMs. */
@Serializable
data class PostPerformanceResponse(
    val stats: PublicationStatsResponse,
    val ageHours: Double?,
    val byAge: List<AgeComparisonResponse>,
    val ratesPercentOfViews: InteractionRatesResponse,
    val dmsSent: Int,
    val trialReel: Boolean,
)

@Serializable
data class PostPerformanceListResponse(val posts: List<PostPerformanceResponse>)

/** One UTC day of an account. */
@Serializable
data class AccountDayResponse(val date: String, val viewsGained: Long, val followers: Long?, val followersGained: Long?)

/** An account at a glance. */
@Serializable
data class AccountOverviewResponse(
    val account: AccountResponse,
    val followers: Long?,
    val followersCapturedAt: Instant?,
    val followersGained7d: Long?,
    val medianViews24h: Long?,
    val postsMeasured30d: Int,
    val postsOver3x30d: Int,
    val days: List<AccountDayResponse>,
)

@Serializable
data class AccountsOverviewResponse(val accounts: List<AccountOverviewResponse>)

@Serializable
data class CurvePointResponse(val ageHours: Double, val views: Long)

/** A publication's views by age, and its account's median at the same ages. */
@Serializable
data class ViewsCurveResponse(
    val stats: PublicationStatsResponse,
    val points: List<CurvePointResponse>,
    val accountMedian: List<CurvePointResponse>,
    val medianOf: Int,
)
