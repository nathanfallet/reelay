package me.nathanfallet.reelay.presentation.di

import me.nathanfallet.reelay.presentation.config.mcpServer
import me.nathanfallet.reelay.presentation.routes.settings.SettingsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.SettingsWebRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.WebRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.media.MediaFileRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.web.OAuthWebRoutesDependencies
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin module for presentation layer dependencies — the per-resource dependency bundles shared by
 * the HTTP routes and the MCP tools.
 */
val presentationModule: Module = module {
    single { SettingsRoutesDependencies(get(), get()) }
    // The MCP server (single source of the tool catalog: mounted at /mcp and read by the guide page).
    single { mcpServer(get()) }
    single { WebRoutesDependencies(get()) }
    single { SettingsWebRoutesDependencies(get(), get()) }
    single { OAuthWebRoutesDependencies(get(), get(), get()) }
    single { MediaFileRoutesDependencies(get(), get()) }
}
