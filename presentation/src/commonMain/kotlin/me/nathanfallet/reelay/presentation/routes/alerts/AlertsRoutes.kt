package me.nathanfallet.reelay.presentation.routes.alerts

import io.ktor.http.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.api.resources.alerts.AlertsApi
import me.nathanfallet.reelay.api.responses.alerts.AlertsResponse
import me.nathanfallet.reelay.domain.usecases.alerts.AcknowledgeAlertUseCase
import me.nathanfallet.reelay.domain.usecases.alerts.ListAlertsUseCase
import me.nathanfallet.reelay.presentation.extensions.postAction
import me.nathanfallet.reelay.presentation.mappers.alerts.toAlertResponse

/** Use cases the alert surfaces need. Shared by the HTTP routes here and the MCP tools. */
data class AlertsRoutesDependencies(
    val listAlertsUseCase: ListAlertsUseCase,
    val acknowledgeAlertUseCase: AcknowledgeAlertUseCase,
)

fun Route.alertsRoutes(dependencies: AlertsRoutesDependencies) = with(dependencies) {
    get<AlertsApi> { params ->
        call.respond(AlertsResponse(listAlertsUseCase(params.accountId, params.all, params.limit).map { it.toAlertResponse() }))
    }
    postAction<AlertsApi.Acknowledge> { params ->
        val alert = acknowledgeAlertUseCase(params.id)
            ?: return@postAction call.respond(HttpStatusCode.NotFound, "Alert ${params.id} not found")
        call.respond(alert.toAlertResponse())
    }
}
