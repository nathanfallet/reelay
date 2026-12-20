package me.nathanfallet.reelay.domain.models.accounts

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** What a platform says about an account at a given moment. Null where the platform gives nothing. */
@Serializable
data class AccountStats(
    val followers: Long? = null,
    val following: Long? = null,
    val mediaCount: Long? = null,
)

/** One dated reading of an account's [stats]: the history behind followers over time. Append-only. */
@Serializable
data class AccountSnapshot(
    val id: Long,
    val accountId: Long,
    val capturedAt: Instant,
    val stats: AccountStats,
)
