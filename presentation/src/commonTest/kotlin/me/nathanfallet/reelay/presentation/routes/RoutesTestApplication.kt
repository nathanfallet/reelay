package me.nathanfallet.reelay.presentation.routes

import io.ktor.server.application.*
import io.ktor.server.resources.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import me.nathanfallet.reelay.client.ApiClient
import me.nathanfallet.reelay.client.ApiClientImpl
import me.nathanfallet.reelay.presentation.config.configureErrorHandling
import me.nathanfallet.reelay.presentation.config.configureSerialization

/**
 * Serves [routes] the way the app does (same serialization, error mapping, typed resources) and hands back the real
 * [ApiClient] wired to it — so a test covers the route, the wire format and the client in one go.
 */
fun ApplicationTestBuilder.routesUnderTest(routes: Route.() -> Unit): ApiClient {
    application {
        configureSerialization()
        configureErrorHandling()
        install(Resources)
        routing(routes)
    }
    return ApiClientImpl("", clientBuilder = ::createClient)
}
