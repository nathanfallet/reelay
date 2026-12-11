package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.server.freemarker.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.models.settings.SettingGroup
import me.nathanfallet.reelay.domain.models.settings.SettingState
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.settings.InvalidSettingException
import me.nathanfallet.reelay.presentation.extensions.publicBaseUrl
import me.nathanfallet.reelay.presentation.routes.settings.SettingsRoutesDependencies
import me.nathanfallet.reelay.presentation.views.*

/** Use cases the Settings page needs. */
data class SettingsWebRoutesDependencies(
    val settings: SettingsRoutesDependencies,
    val runtimeSettings: RuntimeSettings,
)

/** The Settings page: platform credentials and guard-rails, edited at runtime. */
fun Route.settingsWebRoutes(dependencies: SettingsWebRoutesDependencies) = with(dependencies) {
    suspend fun RoutingContext.render(saved: Boolean, error: String?) {
        val states = settings.listSettingsUseCase()
        val base = call.publicBaseUrl(runtimeSettings)
        call.respond(
            FreeMarkerContent(
                "settings.ftl",
                mapOf(
                    "view" to SettingsView(
                        layout = LayoutView("Settings", "settings"),
                        groups = SettingGroup.entries.map { group ->
                            SettingGroupView(
                                label = group.label,
                                description = group.description,
                                settings = states.filter { it.setting.group == group }.map { it.toField() },
                            )
                        },
                        redirectUris = listOf("instagram", "tiktok", "youtube").map {
                            RedirectUriView(it.replaceFirstChar(Char::uppercase), "$base/oauth/$it/callback")
                        },
                        saved = saved,
                        error = error,
                    )
                ),
            )
        )
    }

    get("/settings") {
        render(saved = call.request.queryParameters["saved"] != null, error = null)
    }
    post("/settings") {
        val params = call.receiveParameters()
        val changes = Setting.entries.filter { params.contains(it.key) }.associateWith { params[it.key] }
        val cleared = params.getAll("clear").orEmpty().mapNotNull { Setting.fromKey(it) }.toSet()
        try {
            settings.updateSettingsUseCase(changes, cleared)
        } catch (e: InvalidSettingException) {
            return@post render(saved = false, error = e.message)
        }
        call.respondRedirect("/settings?saved=1")
    }
}

private fun SettingState.toField() = SettingFieldView(
    key = setting.key,
    label = setting.label,
    description = setting.description,
    secret = setting.secret,
    stored = isSet,
    value = if (setting.secret || !isSet) "" else value.orEmpty(),
    placeholder = setting.defaultValue ?: "",
)
