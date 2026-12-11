package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.server.application.*
import io.ktor.server.freemarker.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.modelcontextprotocol.kotlin.sdk.server.Server
import me.nathanfallet.reelay.presentation.config.accessToken
import me.nathanfallet.reelay.presentation.extensions.requestBaseUrl
import me.nathanfallet.reelay.presentation.views.LayoutView
import me.nathanfallet.reelay.presentation.views.McpGuideView
import me.nathanfallet.reelay.presentation.views.ToolInfoView

/** Use cases the general web pages need. */
data class WebRoutesDependencies(
    val mcpServer: Server,
)

/** The server-rendered web UI shell: the home redirect and the MCP guide. */
fun Route.webRoutes(dependencies: WebRoutesDependencies) = with(dependencies) {
    get("/") {
        call.respondRedirect("/posts")
    }
    get("/mcp-guide") {
        val mcpUrl = "${call.requestBaseUrl()}/mcp"
        val protected = call.application.accessToken() != null
        val header = if (protected) " --header \"Authorization: Bearer \$REELAY_ACCESS_TOKEN\"" else ""
        val desktopHeaders = if (protected) {
            ",\n      \"headers\": { \"Authorization\": \"Bearer <REELAY_ACCESS_TOKEN>\" }"
        } else ""
        call.respond(
            FreeMarkerContent(
                "mcp.ftl",
                mapOf(
                    "view" to McpGuideView(
                        layout = LayoutView("MCP", "mcp"),
                        mcpUrl = mcpUrl,
                        authLabel = if (protected) "bearer token" else "local · no auth",
                        claudeCodeCommand = "claude mcp add --transport http reelay $mcpUrl$header",
                        desktopConfig = "{\n  \"mcpServers\": {\n    \"reelay\": {\n      \"type\": \"http\",\n" +
                                "      \"url\": \"$mcpUrl\"$desktopHeaders\n    }\n  }\n}",
                        // Generated live from the registered tools, so it never goes stale.
                        tools = mcpServer.tools.values
                            .map { ToolInfoView(it.tool.name, it.tool.description ?: "") }
                            .sortedBy { it.name },
                    )
                ),
            )
        )
    }
}
