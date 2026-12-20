package me.nathanfallet.reelay.api.resources.watch

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/** The accounts followed for study (POST follows one, by username). */
@Serializable
@Resource("/api/watch/accounts")
class WatchedAccountsApi {

    /** One followed account with its followers over the last [days] days and its posts (DELETE unfollows). */
    @Serializable
    @Resource("{id}")
    class Id(val parent: WatchedAccountsApi = WatchedAccountsApi(), val id: Long, val days: Int = 90) {

        /** Reads the account now (POST). */
        @Serializable
        @Resource("read")
        class Read(val parent: Id)
    }
}

/** The posts at [minMultiple]× their account's median and more, the flops, and what each group shares. */
@Serializable
@Resource("/api/watch/outliers")
class OutliersApi(
    val minMultiple: Double = 3.0,
    val days: Int = 30,
    val niche: String? = null,
    val accountId: Long? = null,
    val limit: Int = 50,
)

/** A watched post from its link, shortcode or id, with all its readings. */
@Serializable
@Resource("/api/watch/videos")
class WatchedVideoApi(val url: String)
