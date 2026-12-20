package me.nathanfallet.reelay.api.resources.accounts

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/** The supported platforms: configured or not, and their capabilities. */
@Serializable
@Resource("/api/platforms")
class PlatformsApi

/** The connected accounts (connecting one is a browser flow: /accounts/connect/{platform}). */
@Serializable
@Resource("/api/accounts")
class AccountsApi {

    @Serializable
    @Resource("{id}")
    class Id(val parent: AccountsApi = AccountsApi(), val id: Long) {

        /** The account's own cadence rule. */
        @Serializable
        @Resource("cadence")
        class Cadence(val parent: Id)

        /** Queues the import of the posts already live on the account (POST, answers 202). */
        @Serializable
        @Resource("import")
        class Import(val parent: Id)

        /** The account's readings (followers, following, posts) over the last [days] days. */
        @Serializable
        @Resource("snapshots")
        class Snapshots(val parent: Id, val days: Int = 90)
    }
}

/** Whether one more publication at [at] fits an account's cadence. */
@Serializable
@Resource("/api/cadence")
class CadenceApi(val accountId: Long, val at: String? = null)
