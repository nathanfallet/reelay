package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.settings.Setting

/** Stores the runtime settings. Secret ones are sealed at rest by the implementation. */
interface SettingsRepository {

    /** The stored value, or null when unset (the default is applied by the caller). */
    suspend fun get(setting: Setting): String?

    /** The settings that have a stored value. */
    suspend fun storedKeys(): Set<Setting>

    /** Stores [value], or removes the setting when it is null. */
    suspend fun set(setting: Setting, value: String?)

}
