package me.nathanfallet.reelay.presentation.mappers.watch

import me.nathanfallet.reelay.api.responses.watch.*
import me.nathanfallet.reelay.domain.models.watch.*

/** A median shift this far from 1 (halved or doubled) is a median break: a change of format or of reach. */
fun WatchedAccountSummary.medianBreak(): Boolean = medianShift?.let { it <= 0.5 || it >= 2.0 } ?: false

fun WatchedAccountSummary.toResponse() = WatchedAccountResponse(
    id = account.id,
    platform = account.platform.name.lowercase(),
    username = account.username,
    niche = account.niche,
    name = account.name,
    followers = followers,
    followersGained7d = followersGained7d,
    videosTracked = videosTracked,
    medianViews = medianViews,
    previousMedianViews = previousMedianViews,
    medianShift = medianShift,
    medianBreak = medianBreak(),
    outliers30d = outliers30d,
    flops30d = flops30d,
    lastReadAt = account.lastReadAt,
    nextReadAt = account.nextReadAt,
    lastError = account.lastError,
)

fun WatchedVideoStats.toResponse() = WatchedVideoResponse(
    id = video.id,
    accountId = video.watchedAccountId,
    username = username,
    niche = niche,
    remoteId = video.remoteId,
    permalink = video.permalink,
    mediaType = video.mediaType,
    caption = video.caption,
    publishedAt = video.publishedAt,
    views = views,
    likes = likes,
    comments = comments,
    capturedAt = capturedAt,
    ageHours = ageHours,
    comparedAtHours = comparedAtHours,
    comparedViews = comparedViews,
    accountMedian = accountMedian,
    medianMultiple = medianMultiple,
    likeRate = likeRate,
    commentRate = commentRate,
)

fun WatchedAccountDetail.toResponse() = WatchedAccountDetailResponse(
    account = summary.toResponse(),
    readings = readings.map { WatchedAccountReadingResponse(it.capturedAt, it.followers, it.mediaCount) },
    videos = videos.map { it.toResponse() },
)

fun GroupProfile.toResponse() = GroupProfileResponse(
    count, medianViews, medianMultiple, medianCaptionLength, medianLikeRate, medianCommentRate, hoursUtc, mediaTypes,
)

fun OutlierReport.toResponse() = OutlierReportResponse(
    minMultiple = minMultiple,
    outliers = outliers.map { it.toResponse() },
    flops = flops.map { it.toResponse() },
    winners = winners.toResponse(),
    losers = losers.toResponse(),
)

fun WatchedVideoTimeline.toResponse() = WatchedVideoTimelineResponse(
    video = stats.toResponse(),
    readings = readings.map { WatchedVideoReadingResponse(it.capturedAt, it.views, it.likes, it.comments) },
)
