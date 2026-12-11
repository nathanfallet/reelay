package me.nathanfallet.reelay.presentation.extensions

import io.ktor.server.application.*
import io.ktor.server.plugins.*
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.RuntimeSettings

/** The URL of the current request, without path (e.g. `http://localhost:8090`). */
fun ApplicationCall.requestBaseUrl(): String {
    val origin = request.origin
    val defaultPort = (origin.scheme == "http" && origin.serverPort == 80) || (origin.scheme == "https" && origin.serverPort == 443)
    return "${origin.scheme}://${origin.serverHost}" + if (defaultPort) "" else ":${origin.serverPort}"
}

/**
 * The public base URL: the "Public base URL" setting when set, the URL of the current request
 * otherwise. OAuth redirect URIs and signed media links are built from it.
 */
suspend fun ApplicationCall.publicBaseUrl(runtimeSettings: RuntimeSettings): String =
    runtimeSettings.string(Setting.PUBLIC_BASE_URL) ?: requestBaseUrl()
