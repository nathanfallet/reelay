package me.nathanfallet.reelay.domain.models.settings

/**
 * A setting as the surfaces may show it: [value] is null for a secret (only [isSet] says whether one is
 * stored), and falls back to the default for a plain setting left unset.
 */
data class SettingState(
    val setting: Setting,
    val value: String?,
    val isSet: Boolean,
)
