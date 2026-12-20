package me.nathanfallet.reelay.presentation.config

import io.ktor.server.application.*
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import me.nathanfallet.reelay.presentation.routes.accounts.AccountsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.alerts.AlertsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.comments.CommentsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.media.MediaRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.posts.PostsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.publications.PublicationsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.settings.SettingsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.watch.WatchRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.accounts.accountsTools
import me.nathanfallet.reelay.presentation.tools.alerts.alertsTools
import me.nathanfallet.reelay.presentation.tools.comments.commentsTools
import me.nathanfallet.reelay.presentation.tools.media.mediaTools
import me.nathanfallet.reelay.presentation.tools.posts.postsTools
import me.nathanfallet.reelay.presentation.tools.posts.triggersTools
import me.nathanfallet.reelay.presentation.tools.publications.statsTools
import me.nathanfallet.reelay.presentation.tools.settings.settingsTools
import me.nathanfallet.reelay.presentation.tools.watch.watchTools
import org.koin.ktor.ext.get

const val MCP_SERVER_NAME = "reelay"
const val MCP_SERVER_VERSION = "1.0.0"

/**
 * Builds the MCP [Server] with every tool registered **once**. This is the single source of truth for
 * the tool catalog: both the `/mcp` mount and the web guide page read from the returned instance
 * (`server.tools`), so the guide can never drift out of sync with what's actually exposed.
 *
 * ⚠️ When you add a new `*Tools(...)` group, register it here — that's all: the guide page picks it up
 * automatically.
 */
fun mcpServer(
    settingsDependencies: SettingsRoutesDependencies,
    accountsDependencies: AccountsRoutesDependencies,
    mediaDependencies: MediaRoutesDependencies,
    postsDependencies: PostsRoutesDependencies,
    publicationsDependencies: PublicationsRoutesDependencies,
    commentsDependencies: CommentsRoutesDependencies,
    alertsDependencies: AlertsRoutesDependencies,
    watchDependencies: WatchRoutesDependencies,
): Server = Server(
    Implementation(name = MCP_SERVER_NAME, version = MCP_SERVER_VERSION),
    ServerOptions(
        capabilities = ServerCapabilities(tools = ServerCapabilities.Tools(listChanged = null)),
    ),
).apply {
    accountsTools(accountsDependencies)
    mediaTools(mediaDependencies)
    postsTools(postsDependencies, publicationsDependencies)
    statsTools(publicationsDependencies)
    commentsTools(commentsDependencies)
    triggersTools(postsDependencies)
    alertsTools(alertsDependencies)
    watchTools(watchDependencies)
    settingsTools(settingsDependencies)
}

/**
 * Mounts the MCP server at `POST /mcp` (Streamable HTTP). The [Server] is a Koin singleton (built once
 * by [mcpServer]), and the SDK's DSL hands that same instance to every session.
 *
 * Without an access token, DNS-rebinding protection keeps the endpoint to localhost, which is exactly
 * what a local tool wants. With one, the token gate (see [configureSecurity]) protects it and any host
 * may call it — a remote agent included.
 */
fun Application.configureMcp() {
    val server = get<Server>()
    mcpStreamableHttp(path = "/mcp", enableDnsRebindingProtection = accessToken() == null) { server }
}
