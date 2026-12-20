package me.nathanfallet.reelay.presentation.tools.watch

import io.modelcontextprotocol.kotlin.sdk.server.Server
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.nathanfallet.reelay.api.responses.watch.WatchedAccountsResponse
import me.nathanfallet.reelay.presentation.mappers.watch.toResponse
import me.nathanfallet.reelay.presentation.routes.watch.NOT_WATCHED
import me.nathanfallet.reelay.presentation.routes.watch.WatchRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.*

/**
 * Registers the account watch MCP tools: other people's public professional accounts, read once a day
 * through Instagram Business Discovery, their posts compared to their own usual at equal age.
 */
fun Server.watchTools(dependencies: WatchRoutesDependencies) = with(dependencies) {
    tool(
        name = "follow_account",
        description = "Follow someone else's public Instagram professional (business or creator) account to study it: " +
                "it is read at once (followers, its 50 latest posts with views, likes, comments, caption, link), then " +
                "once a day, and the history is kept. Personal accounts cannot be read and are refused at once with " +
                "the reason. Following an account again only changes its niche.",
        inputSchema = schema(required = listOf("username")) {
            stringProperty("username", "The username, with or without @, or the profile link.")
            stringProperty("niche", "A free label to group accounts (e.g. fitness, cooking), used by find_outliers.")
        },
    ) { request ->
        toolJson(followAccountUseCase(request.requireString("username"), request.string("niche")).toResponse())
    }
    tool(
        name = "unfollow_account",
        description = "Stop following a watched account; its readings and posts are deleted.",
        inputSchema = schema(required = listOf("accountId")) {
            integerProperty("accountId", "The watched account id (see list_followed_accounts).")
        },
    ) { request ->
        val id = request.requireLong("accountId")
        if (!unfollowAccountUseCase(id)) return@tool toolError("Watched account $id not found.")
        toolJson(buildJsonObject { put("unfollowed", true); put("accountId", id) })
    }
    tool(
        name = "list_followed_accounts",
        description = "The followed accounts at a glance: followers and their change over 7 days, posts tracked, median " +
                "views after a week of the 10 latest posts, the same median for the 10 before (medianBreak when it " +
                "halved or doubled: a change of format or of reach), posts of the last 30 days at 3× their median " +
                "and more or under half, and the last read error if any.",
    ) {
        toolJson(WatchedAccountsResponse(listWatchedAccountsUseCase().map { it.toResponse() }))
    }
    tool(
        name = "account_snapshot",
        description = "One followed account in full: its summary, its followers over time, and each post with its " +
                "latest views, likes, comments, its views at equal age against the median of the account's 10 " +
                "previous posts at that age (medianMultiple), and likes and comments in % of views. Add refresh to " +
                "read it now instead of waiting for the daily reading.",
        inputSchema = schema(required = listOf("accountId")) {
            integerProperty("accountId", "The watched account id (see list_followed_accounts).")
            integerProperty("days", "How many days of followers history (default 90).")
            booleanProperty("refresh", "Read the account now first (default false).")
        },
    ) { request ->
        val id = request.requireLong("accountId")
        val detail = if (request.boolean("refresh") == true) readWatchedAccountUseCase(id)
        else getWatchedAccountUseCase(id, request.int("days") ?: 90)
        detail?.let { toolJson(it.toResponse()) } ?: toolError("Watched account $id not found.")
    }
    tool(
        name = "find_outliers",
        description = "The posts to look at, across the followed accounts: those at minMultiple× their account's " +
                "median and more (highest first), and the flops under half of it. Always at equal age (the post's age " +
                "at its latest reading, capped at a week, against the account's 10 previous posts at that age), " +
                "never before 24 hours. Also gives what the winners and the flops share: median views, caption " +
                "length, like and comment rates, publication hours (UTC), media types. A post published before the " +
                "account was followed is compared once it is a week old.",
        inputSchema = schema {
            numberProperty("minMultiple", "The multiple of the median an outlier reaches (default 3; e.g. 5 or 10).")
            integerProperty("days", "Posts published in the last days (default 30).")
            stringProperty("niche", "Only the accounts of this niche.")
            integerProperty("accountId", "Only this watched account.")
            integerProperty("limit", "Most posts per list (default 50).")
        },
    ) { request ->
        val report = findOutliersUseCase(
            request.double("minMultiple") ?: 3.0, request.int("days") ?: 30, request.string("niche"),
            request.long("accountId"), request.int("limit") ?: 50,
        )
        toolJson(report.toResponse())
    }
    tool(
        name = "get_video",
        description = "A post of a followed account from its link (instagram.com/reel/... or /p/...), its shortcode or " +
                "its id: its numbers against its account's median at equal age, and every daily reading. Only the " +
                "posts of followed accounts are known: follow the account first.",
        inputSchema = schema(required = listOf("url")) {
            stringProperty("url", "The post's link, shortcode or id.")
        },
    ) { request ->
        getWatchedVideoUseCase(request.requireString("url"))?.let { toolJson(it.toResponse()) } ?: toolError(NOT_WATCHED)
    }
}
