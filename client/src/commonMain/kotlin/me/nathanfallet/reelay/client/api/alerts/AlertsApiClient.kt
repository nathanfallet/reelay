package me.nathanfallet.reelay.client.api.alerts

import me.nathanfallet.reelay.api.responses.alerts.AlertResponse
import me.nathanfallet.reelay.api.responses.alerts.AlertsResponse

/** The alerts. */
interface AlertsApiClient {
    suspend fun getAll(accountId: Long? = null, all: Boolean = false, limit: Int = 50): AlertsResponse
    suspend fun acknowledge(id: Long): AlertResponse
}
