package me.nathanfallet.reelay.api.resources.alerts

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/** The alerts (throttling, failed publications, accounts to reconnect). */
@Serializable
@Resource("/api/alerts")
class AlertsApi(val accountId: Long? = null, val all: Boolean = false, val limit: Int = 50) {

    @Serializable
    @Resource("{id}/acknowledge")
    class Acknowledge(val parent: AlertsApi = AlertsApi(), val id: Long)
}
