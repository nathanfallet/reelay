package me.nathanfallet.reelay.presentation.tools.settings

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import me.nathanfallet.reelay.presentation.mappers.settings.toSettingResponse
import me.nathanfallet.reelay.presentation.routes.settings.SettingsRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.toolJson

/**
 * Registers the settings MCP tools. Read-only on purpose: an agent can see what is missing (and tell
 * the human where to set it), but app secrets are typed by a human on the Settings page.
 */
fun Server.settingsTools(dependencies: SettingsRoutesDependencies) = with(dependencies) {
    addTool(
        name = "get_settings",
        description = "List reelay's runtime settings (platform app credentials, public URL, guard-rail defaults) " +
                "and whether each is set. Secret values are never returned. Use it to explain what is missing " +
                "before connecting a platform; settings are changed by a human on the web Settings page.",
        inputSchema = ToolSchema(),
    ) {
        toolJson(listSettingsUseCase().map { it.toSettingResponse() })
    }
}
