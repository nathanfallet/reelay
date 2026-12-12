package me.nathanfallet.reelay.api.requests.accounts

import kotlinx.serialization.Serializable

/** An account's own cadence rule; a null value falls back to the default of the settings. */
@Serializable
data class UpdateCadenceRequest(
    val maxPostsPerDay: Int? = null,
    val minGapMinutes: Int? = null,
)
