package me.nathanfallet.reelay.presentation.routes.settings

import io.ktor.http.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.api.requests.settings.UpdateSettingsRequest
import me.nathanfallet.reelay.api.resources.settings.SettingsApi
import me.nathanfallet.reelay.api.responses.settings.SettingsResponse
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.usecases.settings.InvalidSettingException
import me.nathanfallet.reelay.domain.usecases.settings.ListSettingsUseCase
import me.nathanfallet.reelay.domain.usecases.settings.UpdateSettingsUseCase
import me.nathanfallet.reelay.presentation.mappers.settings.toSettingResponse

/** Use cases the settings surfaces need. Shared by the HTTP routes, the web page and the MCP tools. */
data class SettingsRoutesDependencies(
    val listSettingsUseCase: ListSettingsUseCase,
    val updateSettingsUseCase: UpdateSettingsUseCase,
)

fun Route.settingsRoutes(dependencies: SettingsRoutesDependencies) = with(dependencies) {
    get<SettingsApi> {
        call.respond(SettingsResponse(listSettingsUseCase().map { it.toSettingResponse() }))
    }
    put<SettingsApi, UpdateSettingsRequest> { _, request ->
        val unknown = (request.values.keys + request.clear).filter { Setting.fromKey(it) == null }
        if (unknown.isNotEmpty()) {
            return@put call.respond(HttpStatusCode.BadRequest, "Unknown setting(s): ${unknown.joinToString()}")
        }
        try {
            updateSettingsUseCase(
                changes = request.values.mapKeys { Setting.fromKey(it.key)!! },
                cleared = request.clear.mapTo(mutableSetOf()) { Setting.fromKey(it)!! },
            )
        } catch (e: InvalidSettingException) {
            return@put call.respond(HttpStatusCode.BadRequest, e.message ?: "Invalid setting")
        }
        call.respond(SettingsResponse(listSettingsUseCase().map { it.toSettingResponse() }))
    }
}
