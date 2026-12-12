package me.nathanfallet.reelay.client.api.alerts

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import me.nathanfallet.reelay.api.resources.alerts.AlertsApi
import me.nathanfallet.reelay.api.responses.alerts.AlertResponse
import me.nathanfallet.reelay.api.responses.alerts.AlertsResponse

/** [AlertsApiClient] backed by the shared Ktor [HttpClient]. */
class AlertsApiClientImpl(
    private val client: HttpClient,
) : AlertsApiClient {

    override suspend fun getAll(accountId: Long?, all: Boolean, limit: Int): AlertsResponse =
        client.get(AlertsApi(accountId, all, limit)).body()

    override suspend fun acknowledge(id: Long): AlertResponse = client.post(AlertsApi.Acknowledge(id = id)).body()

}
