package me.nathanfallet.reelay.presentation.tools.publications

import io.modelcontextprotocol.kotlin.sdk.server.Server
import me.nathanfallet.reelay.api.responses.metrics.RetentionCurvesResponse
import me.nathanfallet.reelay.api.responses.metrics.SnapshotsResponse
import me.nathanfallet.reelay.api.responses.publications.AccountsOverviewResponse
import me.nathanfallet.reelay.api.responses.publications.PostPerformanceListResponse
import me.nathanfallet.reelay.api.responses.publications.PublicationStatsListResponse
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.presentation.extensions.parsePlatform
import me.nathanfallet.reelay.presentation.extensions.parsePublicationStates
import me.nathanfallet.reelay.presentation.mappers.publications.toComparisonResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toPublicationStatsResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toRetentionCurveResponse
import me.nathanfallet.reelay.presentation.routes.publications.NO_RETENTION
import me.nathanfallet.reelay.presentation.mappers.publications.toResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toSnapshotResponse
import kotlin.time.Instant
import me.nathanfallet.reelay.presentation.routes.publications.PublicationsRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.*

/** Registers the statistics MCP tools. Shares [PublicationsRoutesDependencies] with the HTTP routes. */
fun Server.statsTools(dependencies: PublicationsRoutesDependencies) = with(dependencies) {
    tool(
        name = "list_publications",
        description = "List publications with their post, account and latest metrics. By default the live ones " +
                "(newest first); states=SCHEDULED,QUEUED lists what is coming (soonest first). A metric the " +
                "platform does not give is null, never 0.",
        inputSchema = schema {
            stringProperty("states", "Comma-separated: SCHEDULED, QUEUED, PUBLISHING, AWAITING_CREATOR, PUBLISHED, FAILED, CANCELLED. Default PUBLISHED.")
            integerProperty("accountId", "Only this account.")
            stringProperty("platform", "Only this platform: instagram, tiktok or youtube.")
            integerProperty("limit", "How many (default 50).")
        },
    ) { request ->
        val states = parsePublicationStates(request.string("states")) ?: setOf(PublicationState.PUBLISHED)
        val stats = listPublicationStatsUseCase(states, request.long("accountId"), parsePlatform(request.string("platform")), request.int("limit") ?: 50)
        toolJson(PublicationStatsListResponse(stats.map { it.toPublicationStatsResponse() }))
    }
    tool(
        name = "get_publication_metrics",
        description = "Every metrics reading of a publication, oldest first (H+1, H+2, H+6, H+24, D+3, D+7, then " +
                "weekly; manual refreshes too), each labelled by the publication's age. Readings are never " +
                "overwritten, so this is the growth curve.",
        inputSchema = schema(required = listOf("publicationId")) { integerProperty("publicationId", "The publication id.") },
    ) { request ->
        toolJson(SnapshotsResponse(getPublicationMetricsUseCase(request.requireLong("publicationId")).map { it.toSnapshotResponse() }))
    }
    tool(
        name = "refresh_metrics",
        description = "Read a live publication's metrics now (an extra reading, outside the schedule).",
        inputSchema = schema(required = listOf("publicationId")) { integerProperty("publicationId", "The publication id.") },
    ) { request ->
        val id = request.requireLong("publicationId")
        val snapshot = captureSnapshotUseCase(id, scheduled = false) ?: return@tool toolError("Publication $id is not live.")
        toolJson(snapshot.toSnapshotResponse())
    }
    tool(
        name = "get_retention_curve",
        description = "The retention curves of a publication, newest first: 100 points evenly spread over the " +
                "video, each the percent of viewers still watching (above 100 when they rewatch). Read from the " +
                "YouTube Analytics API at D+3, D+7 and weekly; refresh=true reads it now. Instagram and TikTok " +
                "expose no retention curve, so they have none.",
        inputSchema = schema(required = listOf("publicationId")) {
            integerProperty("publicationId", "The publication id.")
            booleanProperty("refresh", "Read the curve from the platform now first (default false).")
        },
    ) { request ->
        val id = request.requireLong("publicationId")
        if (request.boolean("refresh") == true) captureRetentionUseCase(id) ?: return@tool toolError(NO_RETENTION)
        toolJson(RetentionCurvesResponse(listRetentionCurvesUseCase(id).map { it.toRetentionCurveResponse() }))
    }
    tool(
        name = "get_accounts_overview",
        description = "Every connected account at a glance: followers (and gained over 7 days), the median views at " +
                "24 h of its 10 latest measured posts, how many posts of the last 30 days beat 3x that median, and " +
                "one row per UTC day: views gained by all its posts that day (interpolated between readings) and " +
                "followers. Use it for the evening review.",
        inputSchema = schema {
            integerProperty("days", "How many UTC days, today included (default 14).")
        },
    ) { request ->
        toolJson(AccountsOverviewResponse(getAccountsOverviewUseCase(request.int("days") ?: 14).map { it.toResponse() }))
    }
    tool(
        name = "list_post_stats",
        description = "The posts table: live posts newest first, with the latest reading, interaction rates in % of " +
                "views (likes, comments, shares, saves), trigger DMs sent, a trial reel flag, and views at H+2, H+24 " +
                "and D+3 against the account's median at the same age (median of its 10 previous posts measured " +
                "then; multiple = views / median). Null where the post is not that old or the account has too few " +
                "measured posts.",
        inputSchema = schema {
            integerProperty("accountId", "Only this account.")
            stringProperty("since", "Published at or after this ISO-8601 instant.")
            stringProperty("until", "Published before this ISO-8601 instant.")
            booleanProperty("trialOnly", "Only trial reels.")
            integerProperty("limit", "How many at most (default 200).")
        },
    ) { request ->
        fun instant(name: String) = request.string(name)?.let { runCatching { Instant.parse(it) }.getOrNull() }
        if (request.string("since") != null && instant("since") == null) return@tool toolError("\"since\" is not an ISO-8601 instant.")
        if (request.string("until") != null && instant("until") == null) return@tool toolError("\"until\" is not an ISO-8601 instant.")
        val posts = listPostPerformanceUseCase(
            request.long("accountId"), instant("since"), instant("until"), request.boolean("trialOnly") ?: false, request.int("limit") ?: 200,
        )
        toolJson(PostPerformanceListResponse(posts.map { it.toResponse() }))
    }
    tool(
        name = "get_views_curve",
        description = "A publication's views by age (hours since it went live, one point per reading) against its " +
                "account's median curve at the same ages (median of its 10 previous posts), to see when a post " +
                "takes off or stalls compared with the usual.",
        inputSchema = schema(required = listOf("publicationId")) {
            integerProperty("publicationId", "The publication id (see list_publications or list_post_stats).")
        },
    ) { request ->
        val id = request.requireLong("publicationId")
        val curve = getViewsCurveUseCase(id) ?: return@tool toolError("Publication $id not found.")
        toolJson(curve.toResponse())
    }
    tool(
        name = "top_posts",
        description = "The best live publications of the last days, by views (then reach), with their latest metrics.",
        inputSchema = schema {
            integerProperty("accountId", "Only this account.")
            stringProperty("platform", "Only this platform: instagram, tiktok or youtube.")
            integerProperty("days", "Published in the last N days (default 30).")
            integerProperty("limit", "How many (default 10).")
        },
    ) { request ->
        val top = topPublicationsUseCase(request.long("accountId"), parsePlatform(request.string("platform")), request.int("days") ?: 30, request.int("limit") ?: 10)
        toolJson(PublicationStatsListResponse(top.map { it.toPublicationStatsResponse() }))
    }
    tool(
        name = "compare_publications",
        description = "Compare publications at the same age (ageHours after going live, default 24): the given ids, " +
                "or the latest of an account or platform. Also summarizes by publication method (API, inbox " +
                "draft, manual) to see whether the method changes the reach. Too-young publications are left out.",
        inputSchema = schema {
            arrayProperty("publicationIds", "integer", "The publications to compare.")
            integerProperty("accountId", "Or the latest of this account.")
            stringProperty("platform", "Or the latest on this platform: instagram, tiktok or youtube.")
            integerProperty("ageHours", "Compare at this age, in hours (default 24).")
            integerProperty("limit", "How many at most (default 30).")
        },
    ) { request ->
        val comparison = comparePublicationsUseCase(
            request.longList("publicationIds"), request.long("accountId"), parsePlatform(request.string("platform")),
            request.int("ageHours") ?: 24, request.int("limit") ?: 30,
        )
        toolJson(comparison.toComparisonResponse())
    }
}
