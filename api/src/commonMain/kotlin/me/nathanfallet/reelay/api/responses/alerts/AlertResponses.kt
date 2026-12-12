package me.nathanfallet.reelay.api.responses.alerts

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** An alert. [kind] is LOW_VIEWS_EARLY, BELOW_MEDIAN_STREAK, PUBLISH_FAILED or AUTH_EXPIRED. */
@Serializable
data class AlertResponse(
    val id: Long,
    val accountId: Long,
    val publicationId: Long?,
    val kind: String,
    val message: String,
    val createdAt: Instant,
    val acknowledgedAt: Instant?,
)

@Serializable
data class AlertsResponse(val alerts: List<AlertResponse>)
