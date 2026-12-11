package me.nathanfallet.reelay.api.requests.settings

import kotlinx.serialization.Serializable

/**
 * Changes some settings, keyed by setting key (e.g. `instagram.appId`). A blank value for a secret
 * keeps the stored one; a blank value for a plain setting restores its default. [clear] removes
 * settings explicitly (secrets included).
 */
@Serializable
data class UpdateSettingsRequest(
    val values: Map<String, String> = emptyMap(),
    val clear: List<String> = emptyList(),
)
