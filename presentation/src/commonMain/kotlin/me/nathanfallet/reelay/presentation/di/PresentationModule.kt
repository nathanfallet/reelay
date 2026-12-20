package me.nathanfallet.reelay.presentation.di

import me.nathanfallet.reelay.presentation.config.mcpServer
import me.nathanfallet.reelay.presentation.routes.accounts.AccountsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.alerts.AlertsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.comments.CommentsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.media.MediaRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.posts.PostsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.publications.PublicationsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.settings.SettingsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.watch.WatchRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.SettingsWebRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.WebRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.media.MediaFileRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.OAuthWebRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.webhooks.InstagramWebhookRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.DashboardWebRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.WatchWebRoutesDependencies
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin module for presentation layer dependencies — the per-resource dependency bundles shared by
 * the HTTP routes and the MCP tools.
 */
val presentationModule: Module = module {
    single { SettingsRoutesDependencies(get(), get()) }
    single { AccountsRoutesDependencies(get(), get(), get(), get(), get(), get(), get(), get()) }
    single { MediaRoutesDependencies(get(), get(), get(), get(), get()) }
    single { PostsRoutesDependencies(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single { PublicationsRoutesDependencies(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single { CommentsRoutesDependencies(get(), get(), get(), get()) }
    single { AlertsRoutesDependencies(get(), get()) }
    single { WatchRoutesDependencies(get(), get(), get(), get(), get(), get(), get()) }
    // The MCP server (single source of the tool catalog: mounted at /mcp and read by the guide page).
    single { mcpServer(get(), get(), get(), get(), get(), get(), get(), get()) }
    single { WebRoutesDependencies(get()) }
    single { InstagramWebhookRoutesDependencies(get(), get(), get()) }
    single { DashboardWebRoutesDependencies(get(), get(), get(), get(), get(), get(), get()) }
    single { SettingsWebRoutesDependencies(get(), get()) }
    single { WatchWebRoutesDependencies(get(), get()) }
    single { OAuthWebRoutesDependencies(get(), get(), get()) }
    single { MediaFileRoutesDependencies(get(), get()) }
}
