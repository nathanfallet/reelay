package me.nathanfallet.reelay.presentation.mappers.publications

import me.nathanfallet.reelay.api.responses.publications.*
import me.nathanfallet.reelay.domain.models.metrics.*
import me.nathanfallet.reelay.presentation.mappers.accounts.toAccountResponse

fun AgeComparison.toResponse() = AgeComparisonResponse(ageHours, views, accountMedian, multiple)

/** [count] as a percentage of [views], null when either is missing (or no views yet). */
internal fun percentOf(count: Long?, views: Long?): Double? =
    if (count == null || views == null || views <= 0) null else count * 100.0 / views

fun MetricValues.interactionRates() = InteractionRatesResponse(
    likes = percentOf(likes, views),
    comments = percentOf(comments, views),
    shares = percentOf(shares, views),
    saves = percentOf(saves, views),
)

fun PostPerformance.toResponse() = PostPerformanceResponse(
    stats = stats.toPublicationStatsResponse(),
    ageHours = ageHours,
    byAge = byAge.map { it.toResponse() },
    ratesPercentOfViews = (stats.latest?.values ?: MetricValues()).interactionRates(),
    dmsSent = dmsSent,
    trialReel = trialReel,
)

fun AccountOverview.toResponse() = AccountOverviewResponse(
    account = account.toAccountResponse(),
    followers = followers,
    followersCapturedAt = followersCapturedAt,
    followersGained7d = followersGained7d,
    medianViews24h = medianViews24h,
    postsMeasured30d = postsMeasured30d,
    postsOver3x30d = postsOver3x30d,
    days = days.map { AccountDayResponse(it.date.toString(), it.viewsGained, it.followers, it.followersGained) },
)

fun ViewsCurve.toResponse() = ViewsCurveResponse(
    stats = stats.toPublicationStatsResponse(),
    points = points.map { CurvePointResponse(it.ageHours, it.views) },
    accountMedian = accountMedian.map { CurvePointResponse(it.ageHours, it.views) },
    medianOf = medianOf,
)
