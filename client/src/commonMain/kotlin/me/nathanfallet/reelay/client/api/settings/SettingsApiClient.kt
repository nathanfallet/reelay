package me.nathanfallet.reelay.client.api.settings

import me.nathanfallet.reelay.api.requests.settings.UpdateSettingsRequest
import me.nathanfallet.reelay.api.responses.settings.SettingsResponse

/** Client for the settings endpoints. */
interface SettingsApiClient {

    /** Reads every setting (secret values are never returned). */
    suspend fun getAll(): SettingsResponse

    /** Applies setting changes and returns the new state. */
    suspend fun update(request: UpdateSettingsRequest): SettingsResponse

}
