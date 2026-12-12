package me.nathanfallet.reelay.presentation.tools.alerts

import io.modelcontextprotocol.kotlin.sdk.server.Server
import me.nathanfallet.reelay.api.responses.alerts.AlertsResponse
import me.nathanfallet.reelay.presentation.mappers.alerts.toAlertResponse
import me.nathanfallet.reelay.presentation.routes.alerts.AlertsRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.*

/** Registers the alert MCP tools. Shares [AlertsRoutesDependencies] with the HTTP routes. */
fun Server.alertsTools(dependencies: AlertsRoutesDependencies) = with(dependencies) {
    tool(
        name = "list_alerts",
        description = "List alerts, newest first: possible throttling (under 10 views at H+2, or a streak of posts " +
                "below a tenth of the account's median), failed publications, accounts to reconnect. Open ones " +
                "only unless all=true.",
        inputSchema = schema {
            integerProperty("accountId", "Only this account.")
            booleanProperty("all", "Include acknowledged alerts.")
            integerProperty("limit", "How many (default 50).")
        },
    ) { request ->
        val alerts = listAlertsUseCase(request.long("accountId"), request.boolean("all") ?: false, request.int("limit") ?: 50)
        toolJson(AlertsResponse(alerts.map { it.toAlertResponse() }))
    }
    tool(
        name = "acknowledge_alert",
        description = "Mark an alert as seen.",
        inputSchema = schema(required = listOf("alertId")) { integerProperty("alertId", "The alert id.") },
    ) { request ->
        val id = request.requireLong("alertId")
        val alert = acknowledgeAlertUseCase(id) ?: return@tool toolError("Alert $id not found.")
        toolJson(alert.toAlertResponse())
    }
}
