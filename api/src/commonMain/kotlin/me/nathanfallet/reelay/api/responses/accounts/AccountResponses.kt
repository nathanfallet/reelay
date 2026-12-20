package me.nathanfallet.reelay.api.responses.accounts

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** A supported platform. [capabilities] are the capability names (PUBLISH_VIDEO, PRIVATE_REPLY…). */
@Serializable
data class PlatformResponse(
    val platform: String,
    val label: String,
    val configured: Boolean,
    val publicationMethod: String,
    val capabilities: List<String>,
)

@Serializable
data class PlatformsResponse(val platforms: List<PlatformResponse>)

/**
 * A connected account. [status] is CONNECTED, NEEDS_REAUTH (reconnect it from the Accounts page) or
 * DISABLED. [maxPostsPerDay] / [minGapMinutes] are the account's own cadence, null for the defaults.
 */
@Serializable
data class AccountResponse(
    val id: Long,
    val platform: String,
    val username: String,
    val displayName: String?,
    val profilePictureUrl: String?,
    val status: String,
    val statusMessage: String?,
    val maxPostsPerDay: Int?,
    val minGapMinutes: Int?,
    val tokenExpiresAt: Instant?,
    val createdAt: Instant,
    val lastImportAt: Instant? = null,
    val nextImportAt: Instant? = null,
    val lastImportError: String? = null,
)

@Serializable
data class AccountsResponse(val accounts: List<AccountResponse>)

/** One dated reading of an account. Null where the platform gave nothing. */
@Serializable
data class AccountSnapshotResponse(
    val capturedAt: Instant,
    val followers: Long?,
    val following: Long?,
    val mediaCount: Long?,
)

/** An account's readings, oldest first. */
@Serializable
data class AccountSnapshotsResponse(val accountId: Long, val snapshots: List<AccountSnapshotResponse>)

/** Whether one more publication fits an account's cadence, why not, and the next slot that fits. */
@Serializable
data class CadenceVerdictResponse(
    val accountId: Long,
    val username: String,
    val at: Instant,
    val maxPostsPerDay: Int,
    val minGapMinutes: Int,
    val allowed: Boolean,
    val reasons: List<String>,
    val nextAllowedAt: Instant?,
)
