package me.nathanfallet.reelay.client

import me.nathanfallet.reelay.client.api.watch.WatchApiClient
import me.nathanfallet.reelay.client.api.accounts.AccountsApiClient
import me.nathanfallet.reelay.client.api.alerts.AlertsApiClient
import me.nathanfallet.reelay.client.api.comments.CommentsApiClient
import me.nathanfallet.reelay.client.api.media.MediaApiClient
import me.nathanfallet.reelay.client.api.posts.PostsApiClient
import me.nathanfallet.reelay.client.api.publications.PublicationsApiClient
import me.nathanfallet.reelay.client.api.settings.SettingsApiClient

/**
 * The reelay API client: a facade exposing one sub-client per resource, so callers write
 * `client.posts.getAll()`. Construct it with [ApiClientImpl] and a base URL.
 */
interface ApiClient {

    /** The runtime settings endpoints. */
    val settings: SettingsApiClient

    /** The platforms, connected accounts and their cadence. */
    val accounts: AccountsApiClient

    /** The media library. */
    val media: MediaApiClient

    /** Posts, their triggers and the DM journal. */
    val posts: PostsApiClient

    /** Publications, their metrics and the comparisons. */
    val publications: PublicationsApiClient

    /** The comments inbox. */
    val comments: CommentsApiClient

    /** The alerts. */
    val alerts: AlertsApiClient

    /** The account watch: other people's accounts followed for study. */
    val watch: WatchApiClient

}
