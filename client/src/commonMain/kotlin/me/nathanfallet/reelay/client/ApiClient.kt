package me.nathanfallet.reelay.client

import me.nathanfallet.reelay.client.api.settings.SettingsApiClient

/**
 * The reelay API client: a facade exposing one sub-client per resource, so callers write
 * `client.posts.getAll()`. Construct it with [ApiClientImpl] and a base URL.
 */
interface ApiClient {

    /** The runtime settings endpoints. */
    val settings: SettingsApiClient

}
