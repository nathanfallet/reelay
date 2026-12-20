package me.nathanfallet.reelay.domain.models.accounts

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.platforms.Platform
import kotlin.time.Instant

/**
 * An account on a platform that reelay publishes to and measures. Its OAuth tokens are kept apart
 * ([AccountTokens], sealed at rest) so that no listing ever carries them.
 *
 * [maxPostsPerDay] and [minGapMinutes] override the cadence defaults of the settings when set.
 * [lastImportAt] is when the posts already on the account were last imported successfully,
 * [lastImportError] why the latest import failed (null once one succeeds).
 */
@Serializable
data class Account(
    val id: Long,
    val platform: Platform,
    val remoteId: String,
    val username: String,
    val displayName: String?,
    val profilePictureUrl: String?,
    val status: AccountStatus,
    val statusMessage: String?,
    val maxPostsPerDay: Int?,
    val minGapMinutes: Int?,
    val tokenExpiresAt: Instant?,
    val nextTokenRefreshAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val lastImportAt: Instant? = null,
    val nextImportAt: Instant? = null,
    val lastImportError: String? = null,
    /** When the account's followers are read next (null: as soon as possible). */
    val nextStatsAt: Instant? = null,
)

/** Whether an account can be used. */
@Serializable
enum class AccountStatus {
    /** Tokens valid: publishing, metrics and comments work. */
    CONNECTED,

    /** The authorization expired or was revoked: reconnect it from the Accounts page. */
    NEEDS_REAUTH,

    /** Turned off by a human: nothing runs for it. */
    DISABLED,
}

/**
 * The OAuth tokens of an account. Never logged, never returned by any surface.
 *
 * [kind] tells the adapter which login flow issued them, when a platform has several (Instagram:
 * `unified` for Unified login, null for Instagram login): each account keeps calling the API its
 * tokens belong to.
 */
@Serializable
data class AccountTokens(
    val accessToken: String,
    val refreshToken: String? = null,
    val accessTokenExpiresAt: Instant? = null,
    val refreshTokenExpiresAt: Instant? = null,
    val scopes: List<String> = emptyList(),
    val kind: String? = null,
) {
    override fun toString(): String = "AccountTokens(•••, expires=$accessTokenExpiresAt, scopes=$scopes)"
}

/** What an adapter learns when an OAuth flow completes: who the account is, and its tokens. */
data class ConnectedAccount(
    val remoteId: String,
    val username: String,
    val displayName: String?,
    val profilePictureUrl: String?,
    val tokens: AccountTokens,
)

/** The cadence rule that applies to an account: its own override, or the defaults. */
@Serializable
data class CadenceRule(
    val maxPostsPerDay: Int,
    val minGapMinutes: Int,
)
