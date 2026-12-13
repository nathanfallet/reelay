package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.services.MissingSettingException
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.accounts.CompleteAccountConnectionUseCase
import me.nathanfallet.reelay.domain.usecases.accounts.InvalidOAuthStateException
import me.nathanfallet.reelay.domain.usecases.accounts.StartAccountConnectionUseCase
import me.nathanfallet.reelay.presentation.extensions.publicBaseUrl

/** Use cases the account connection flow needs. */
data class OAuthWebRoutesDependencies(
    val startAccountConnectionUseCase: StartAccountConnectionUseCase,
    val completeAccountConnectionUseCase: CompleteAccountConnectionUseCase,
    val runtimeSettings: RuntimeSettings,
)

/**
 * Connecting an account: the Connect button leads to `/accounts/connect/{platform}`, which sends the
 * browser to the platform; the platform sends it back to `/oauth/{platform}/callback` (the redirect URI
 * to register in the platform's app, shown on the Settings page). Both end on the Accounts page.
 */
fun Route.oAuthWebRoutes(dependencies: OAuthWebRoutesDependencies) = with(dependencies) {
    fun accountsPage(key: String, value: String) = "/accounts?$key=${value.encodeURLParameter()}"

    get("/accounts/connect/{platform}") {
        val platform = Platform.fromSlug(call.parameters["platform"].orEmpty())
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val redirectUri = "${call.publicBaseUrl(runtimeSettings)}/oauth/${platform.slug}/callback"
        val url = try {
            startAccountConnectionUseCase(platform, redirectUri)
        } catch (e: PlatformException) {
            return@get call.respondRedirect(accountsPage("error", e.message.orEmpty()))
        } catch (e: MissingSettingException) {
            return@get call.respondRedirect(accountsPage("error", e.message.orEmpty()))
        }
        call.respondRedirect(url)
    }

    get("/oauth/{platform}/callback") {
        val platform = Platform.fromSlug(call.parameters["platform"].orEmpty())
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val query = call.request.queryParameters
        query["error"]?.let { error ->
            val reason = query["error_description"] ?: query["error_reason"] ?: error
            return@get call.respondRedirect(accountsPage("error", "${platform.label} refused the connection: $reason"))
        }
        val code = query["code"]
        val state = query["state"]
        if (code.isNullOrBlank() || state.isNullOrBlank()) {
            return@get call.respondRedirect(accountsPage("error", "${platform.label} did not send an authorization code."))
        }
        try {
            val accounts = completeAccountConnectionUseCase(platform, state, code)
            call.respondRedirect(accountsPage("connected", accounts.joinToString(", ") { "@${it.username}" }))
        } catch (e: InvalidOAuthStateException) {
            call.respondRedirect(accountsPage("error", e.message.orEmpty()))
        } catch (e: PlatformException) {
            call.respondRedirect(accountsPage("error", e.message.orEmpty()))
        } catch (e: MissingSettingException) {
            call.respondRedirect(accountsPage("error", e.message.orEmpty()))
        }
    }
}
