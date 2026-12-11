package me.nathanfallet.reelay.client

import io.ktor.client.*
import io.ktor.client.engine.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.client.api.settings.SettingsApiClientImpl

/**
 * [ApiClient] backed by a Ktor [HttpClient].
 *
 * @param baseUrl Where reelay is reachable, applied to every request.
 * @param accessToken The instance's `REELAY_ACCESS_TOKEN`, when it has one.
 * @param clientBuilder Builds the [HttpClient]; overridable so tests can inject a MockEngine.
 */
class ApiClientImpl(
    private val baseUrl: String,
    private val accessToken: String? = null,
    private val clientBuilder: (HttpClientConfig<out HttpClientEngineConfig>.() -> Unit) -> HttpClient = { config ->
        HttpClient(config)
    },
) : ApiClient {

    private val client = clientBuilder {
        expectSuccess = true
        install(Resources)
        install(ContentNegotiation) {
            json(Serialization.json)
        }
        defaultRequest {
            url(baseUrl)
            accessToken?.let { header(HttpHeaders.Authorization, "Bearer $it") }
        }
    }

    override val settings = SettingsApiClientImpl(client)

}
