package me.nathanfallet.reelay.presentation.tools.accounts

import io.modelcontextprotocol.kotlin.sdk.server.Server
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.nathanfallet.reelay.api.responses.accounts.AccountsResponse
import me.nathanfallet.reelay.api.responses.accounts.PlatformsResponse
import me.nathanfallet.reelay.presentation.mappers.accounts.toAccountResponse
import me.nathanfallet.reelay.presentation.mappers.accounts.toCadenceVerdictResponse
import me.nathanfallet.reelay.presentation.mappers.accounts.toPlatformResponse
import me.nathanfallet.reelay.presentation.mappers.accounts.toResponse
import me.nathanfallet.reelay.presentation.routes.accounts.AccountsRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.*
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Registers the account MCP tools. Connecting an account is an OAuth flow a human does in a browser,
 * so there is no tool for it: list_accounts says where to do it.
 */
fun Server.accountsTools(dependencies: AccountsRoutesDependencies) = with(dependencies) {
    tool(
        name = "list_platforms",
        description = "List the platforms reelay supports, whether each is configured (app credentials set on the " +
                "Settings page) and the capabilities its adapter declares (publish video, carousel, trial reel, " +
                "metrics, comments, private reply...). Never ask for something a platform does not declare.",
    ) {
        toolJson(PlatformsResponse(listPlatformsUseCase().map { it.toPlatformResponse() }))
    }
    tool(
        name = "list_accounts",
        description = "List the connected accounts (id, platform, username, status, cadence rule). An account in " +
                "NEEDS_REAUTH must be reconnected by a human on the web Accounts page; new accounts are also " +
                "connected there (an OAuth flow in the browser).",
    ) {
        toolJson(AccountsResponse(listAccountsUseCase().map { it.toAccountResponse() }))
    }
    tool(
        name = "set_account_cadence",
        description = "Change an account's cadence guard: the most posts per rolling 24 hours and the least minutes " +
                "between two posts. Omitted values keep their current setting.",
        inputSchema = schema(required = listOf("accountId")) {
            integerProperty("accountId", "The account id (see list_accounts).")
            integerProperty("maxPostsPerDay", "Most posts in any 24-hour window (at least 1).")
            integerProperty("minGapMinutes", "Least minutes between two posts (0 or more).")
        },
    ) { request ->
        val accountId = request.requireLong("accountId")
        val account = updateAccountCadenceUseCase(accountId, request.int("maxPostsPerDay"), request.int("minGapMinutes"))
            ?: return@tool toolError("Account $accountId not found.")
        toolJson(account.toAccountResponse())
    }
    tool(
        name = "import_published_posts",
        description = "Queue the import of the posts already live on an account (published before reelay, by hand " +
                "in the app, or with another tool), so their metrics are tracked too. It runs on its own when an " +
                "account is connected (the whole history) and every 6 hours (what is new): use this to pick up a " +
                "post just published by hand. Imported posts appear as IMPORTED publications a few seconds later.",
        inputSchema = schema(required = listOf("accountId")) {
            integerProperty("accountId", "The account id (see list_accounts).")
        },
    ) { request ->
        val accountId = request.requireLong("accountId")
        if (!queueImportUseCase(accountId)) return@tool toolError("Account $accountId not found.")
        toolJson(buildJsonObject { put("queued", true); put("accountId", accountId) })
    }
    tool(
        name = "get_account_history",
        description = "An account's readings over time: followers, following and posts count, read every 6 hours " +
                "from the platform's API (oldest first). Use it for followers gained per day or per week.",
        inputSchema = schema(required = listOf("accountId")) {
            integerProperty("accountId", "The account id (see list_accounts).")
            integerProperty("days", "How many days back (default 90).")
        },
    ) { request ->
        val accountId = request.requireLong("accountId")
        getAccountUseCase(accountId) ?: return@tool toolError("Account $accountId not found.")
        toolJson(listAccountSnapshotsUseCase(accountId, request.int("days") ?: 90).toResponse(accountId))
    }
    tool(
        name = "check_cadence",
        description = "Ask the cadence guard whether an account may publish at a time (now by default). When it " +
                "refuses, the answer explains why and suggests the next allowed time.",
        inputSchema = schema(required = listOf("accountId")) {
            integerProperty("accountId", "The account id (see list_accounts).")
            stringProperty("at", "ISO-8601 instant, e.g. 2026-03-01T18:00:00Z. Defaults to now.")
        },
    ) { request ->
        val at = request.string("at")?.let { runCatching { Instant.parse(it) }.getOrNull() ?: return@tool toolError("\"at\" is not an ISO-8601 instant.") }
            ?: Clock.System.now()
        toolJson(checkCadenceUseCase(request.requireLong("accountId"), at).toCadenceVerdictResponse())
    }
}
