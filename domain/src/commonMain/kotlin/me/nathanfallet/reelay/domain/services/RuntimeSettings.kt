package me.nathanfallet.reelay.domain.services

import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.SettingsRepository

/**
 * Typed reads of the runtime settings, defaults applied. Read at the moment of use (never cached at
 * boot), so a change on the Settings page applies to the next job without a restart.
 */
class RuntimeSettings(
    private val settingsRepository: SettingsRepository,
) {

    /** The stored value or the default, null when neither exists or the value is blank. */
    suspend fun string(setting: Setting): String? =
        (settingsRepository.get(setting) ?: setting.defaultValue)?.takeIf { it.isNotBlank() }

    /** The integer value, falling back to the default when unset or unparsable. */
    suspend fun int(setting: Setting): Int =
        string(setting)?.trim()?.toIntOrNull()
            ?: setting.defaultValue?.toIntOrNull()
            ?: error("Setting ${setting.key} has no integer value")

    /** The value, or a [MissingSettingException] naming what to configure. */
    suspend fun require(setting: Setting): String =
        string(setting) ?: throw MissingSettingException(setting)

}

/** A feature needs a setting nobody configured yet. The message says where to set it. */
class MissingSettingException(val setting: Setting) :
    IllegalStateException("\"${setting.label}\" (${setting.group.label}) is not configured: set it on the Settings page.")
