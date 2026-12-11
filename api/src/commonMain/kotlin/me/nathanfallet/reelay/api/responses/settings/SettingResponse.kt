package me.nathanfallet.reelay.api.responses.settings

import kotlinx.serialization.Serializable

/**
 * One runtime setting. [value] is always null for a secret: only [isSet] tells whether one is stored.
 * For a plain setting left unset, [value] is its default.
 */
@Serializable
data class SettingResponse(
    val key: String,
    val group: String,
    val label: String,
    val description: String,
    val type: String,
    val secret: Boolean,
    val isSet: Boolean,
    val value: String?,
    val defaultValue: String?,
)

/** Every runtime setting. */
@Serializable
data class SettingsResponse(
    val settings: List<SettingResponse>,
)
