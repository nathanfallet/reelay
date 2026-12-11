package me.nathanfallet.reelay.domain.models.alerts

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Something a human should look at. The throttle detector raises most of them: platforms throttle an
 * account silently (the app says "no problem" while new posts stay at 0 views).
 */
@Serializable
data class Alert(
    val id: Long,
    val accountId: Long,
    val publicationId: Long?,
    val kind: AlertKind,
    val message: String,
    val createdAt: Instant,
    val acknowledgedAt: Instant?,
)

@Serializable
enum class AlertKind {
    /** A publication sits under the views threshold two hours after going live. */
    LOW_VIEWS_EARLY,

    /** The latest publications of an account are all far under its median. */
    BELOW_MEDIAN_STREAK,

    /** A publication failed for good. */
    PUBLISH_FAILED,

    /** The account must be reconnected. */
    AUTH_EXPIRED,
}

/** What it takes to raise an alert. */
data class AlertPayload(
    val accountId: Long,
    val publicationId: Long?,
    val kind: AlertKind,
    val message: String,
)
