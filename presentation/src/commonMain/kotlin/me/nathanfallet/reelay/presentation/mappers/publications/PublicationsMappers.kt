package me.nathanfallet.reelay.presentation.mappers.publications

import me.nathanfallet.reelay.api.responses.metrics.RetentionCurveResponse
import me.nathanfallet.reelay.api.responses.metrics.RetentionPointResponse
import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve

import me.nathanfallet.reelay.api.responses.metrics.MetricValuesResponse
import me.nathanfallet.reelay.api.responses.metrics.SnapshotResponse
import me.nathanfallet.reelay.api.responses.publications.ComparisonResponse
import me.nathanfallet.reelay.api.responses.publications.MethodSummaryResponse
import me.nathanfallet.reelay.api.responses.publications.PublicationResponse
import me.nathanfallet.reelay.api.responses.publications.PublicationStatsResponse
import me.nathanfallet.reelay.domain.models.metrics.*
import me.nathanfallet.reelay.domain.models.publications.Publication

fun Publication.toPublicationResponse() = PublicationResponse(
    id = id,
    postId = postId,
    accountId = accountId,
    platform = platform.slug,
    method = method.name,
    state = state.name,
    scheduledAt = scheduledAt,
    remoteId = remoteId,
    remoteUrl = remoteUrl,
    publishedAt = publishedAt,
    error = error,
    attempts = attempts,
    snapshotCount = snapshotCount,
    nextSnapshotAt = nextSnapshotAt,
    nextCommentsPollAt = nextCommentsPollAt,
    commentsPolledAt = commentsPolledAt,
    commentsError = commentsError,
)

fun MetricValues.toMetricValuesResponse() = MetricValuesResponse(
    views = views,
    engagedViews = engagedViews,
    reach = reach,
    likes = likes,
    comments = comments,
    shares = shares,
    saves = saves,
    reposts = reposts,
    interactions = interactions,
    followsGained = followsGained,
    profileVisits = profileVisits,
    linkClicks = linkClicks,
    totalWatchTimeSeconds = totalWatchTimeSeconds,
    averageWatchTimeSeconds = averageWatchTimeSeconds,
    completionRate = completionRate,
    skipRate = skipRate,
    trafficSources = trafficSources,
)

fun RetentionCurve.toRetentionCurveResponse() = RetentionCurveResponse(
    id, publicationId, source.name, durationSeconds, capturedAt,
    points.map { RetentionPointResponse(it.seconds, it.fraction, it.percent) },
)

fun MetricSnapshot.toSnapshotResponse() = SnapshotResponse(id, capturedAt, ageMinutes, checkpoint, values.toMetricValuesResponse())

fun PublicationStats.toPublicationStatsResponse() = PublicationStatsResponse(
    publication = publication.toPublicationResponse(),
    caption = post?.caption,
    username = account?.username,
    latest = latest?.toSnapshotResponse(),
    atAge = atAge?.toSnapshotResponse(),
)

fun StatsComparison.toComparisonResponse() = ComparisonResponse(
    ageHours = ageHours,
    publications = rows.map { it.toPublicationStatsResponse() },
    byMethod = byMethod.map { MethodSummaryResponse(it.method.name, it.publications, it.medianViews, it.medianReach) },
)
