package me.nathanfallet.reelay.client.api.settings

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import me.nathanfallet.reelay.api.requests.settings.UpdateSettingsRequest
import me.nathanfallet.reelay.api.resources.settings.SettingsApi
import me.nathanfallet.reelay.api.responses.settings.SettingsResponse

/** [SettingsApiClient] backed by the shared Ktor [HttpClient]. */
class SettingsApiClientImpl(
    private val client: HttpClient,
) : SettingsApiClient {

    override suspend fun getAll(): SettingsResponse = client.get(SettingsApi()).body()

    override suspend fun update(request: UpdateSettingsRequest): SettingsResponse = client
        .put(SettingsApi()) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

}
