package me.nathanfallet.reelay.domain.services.platforms

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.models.watch.DiscoveredAccount
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.AuthorizationRequest
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.comments.RemoteComment
import me.nathanfallet.reelay.domain.models.comments.SentMessage
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.models.metrics.RetentionPoint
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublishOutcome
import me.nathanfallet.reelay.domain.models.publications.PublishRequest
import kotlin.time.Instant

/**
 * Translates one platform's API to reelay's normalized model, and back. Everything platform-specific
 * lives behind it: OAuth, token refresh, endpoints, field names, quotas and rate limits.
 *
 * An adapter declares its [capabilities]; the use cases check them before calling (see
 * [PlatformAdapters.require]), and the defaults below throw [PlatformException.Unsupported] for
 * everything not overridden. Errors come out as [PlatformException]s, never as raw HTTP failures, and
 * never with a token in the message.
 */
interface PlatformAdapter {

    val platform: Platform

    val capabilities: Set<Capability>

    /** How this adapter publishes: by the API, or as a draft in the creator's inbox. */
    val publicationMethod: PublicationMethod

    /** Whether the platform downloads the media from a public URL (then reelay serves signed links). */
    val needsPublicMediaUrls: Boolean get() = false

    /**
     * The platform's own limits on a post (caption length, hashtag count, duration, carousel size),
     * as problems in plain words; empty when the post fits. Checked when a post is scheduled.
     */
    fun validate(post: Post, media: List<MediaAsset>): List<String> = emptyList()

    /** Whether the platform's app credentials are set (otherwise the Connect button explains what to configure). */
    suspend fun isConfigured(): Boolean

    // ---- Authorization ----

    /** The URL to send the browser to, for [redirectUri] and the anti-CSRF [state]. */
    suspend fun authorizationRequest(redirectUri: String, state: String): AuthorizationRequest

    /**
     * Exchanges the callback's [code] for long-lived tokens, and reads who the accounts are: usually
     * one, several when the login shares more than one (never empty: throws instead).
     */
    suspend fun completeAuthorization(code: String, redirectUri: String, codeVerifier: String?): List<ConnectedAccount>

    /**
     * Renews [tokens] before they expire. Returns the new tokens (a platform may rotate the refresh
     * token too). Throws [PlatformException.AuthExpired] when the account must be reconnected.
     */
    suspend fun refreshTokens(account: Account, tokens: AccountTokens): AccountTokens

    /** When [tokens] should next be refreshed, null when they never need it. */
    fun nextTokenRefresh(tokens: AccountTokens, now: Instant): Instant?

    // ---- Publishing ----

    /**
     * Publishes (or resumes publishing, from [PublishRequest.progress]) a post on [account]. A platform
     * that processes media asynchronously answers [PublishOutcome.InProgress] and is called again.
     */
    suspend fun publish(account: Account, tokens: AccountTokens, request: PublishRequest): PublishOutcome =
        throw PlatformException.Unsupported(platform, Capability.PUBLISH_VIDEO)

    /**
     * Resolves a publication registered by hand (a URL or id pasted by a human) to its remote id and
     * canonical URL, so it can be measured like the others.
     */
    suspend fun resolveManualPublication(account: Account, tokens: AccountTokens, reference: String): ResolvedPublication =
        throw PlatformException.Unsupported(platform, Capability.METRICS)

    /**
     * The posts already live on the account, newest first: every one when [after] is null (the whole
     * history), else only those published after it. Needs [Capability.IMPORT].
     */
    suspend fun listPublished(account: Account, tokens: AccountTokens, after: Instant?): List<RemotePublication> =
        throw PlatformException.Unsupported(platform, Capability.IMPORT)

    /**
     * Asks the platform to push the account's new comments to reelay's webhook, in addition to the
     * polling. Returns false when the platform has no such push. Idempotent: called at each connection
     * and with each import.
     */
    suspend fun subscribeToCommentNotifications(account: Account, tokens: AccountTokens): Boolean = false

    suspend fun deletePost(account: Account, tokens: AccountTokens, publication: Publication): Unit =
        throw PlatformException.Unsupported(platform, Capability.DELETE_POST)

    // ---- Measuring ----

    suspend fun fetchMetrics(account: Account, tokens: AccountTokens, publication: Publication): MetricValues =
        throw PlatformException.Unsupported(platform, Capability.METRICS)

    /** The retention curve as the platform gives it (raw points), null when it has none yet. */
    suspend fun fetchRetention(
        account: Account,
        tokens: AccountTokens,
        publication: Publication,
        durationSeconds: Double,
    ): List<RetentionPoint>? = throw PlatformException.Unsupported(platform, Capability.RETENTION_CURVE)

    // ---- Comments ----

    /** The comments of a publication (replies included, with their parent id), newest first. */
    suspend fun fetchComments(account: Account, tokens: AccountTokens, publication: Publication): List<RemoteComment> =
        throw PlatformException.Unsupported(platform, Capability.READ_COMMENTS)

    /** Answers a comment publicly. Returns the reply's remote id. */
    suspend fun replyToComment(account: Account, tokens: AccountTokens, commentRemoteId: String, text: String): String =
        throw PlatformException.Unsupported(platform, Capability.REPLY_TO_COMMENT)

    /** The account's followers, following and posts count, now. */
    suspend fun fetchAccountStats(account: Account, tokens: AccountTokens): AccountStats =
        throw PlatformException.Unsupported(platform, Capability.ACCOUNT_STATS)

    /**
     * Another account's public numbers, read on behalf of [account]: its followers and its latest posts
     * with their views, likes and comments. Only professional accounts can be read this way.
     */
    suspend fun discoverAccount(account: Account, tokens: AccountTokens, username: String): DiscoveredAccount =
        throw PlatformException.Unsupported(platform, Capability.ACCOUNT_DISCOVERY)

    /** Sends a private reply (a DM tied to the comment). Returns the message's id and recipient. */
    suspend fun sendPrivateReply(account: Account, tokens: AccountTokens, commentRemoteId: String, text: String): SentMessage =
        throw PlatformException.Unsupported(platform, Capability.PRIVATE_REPLY)

}

/** A manual publication once the platform has recognized it. */
data class ResolvedPublication(
    val remoteId: String,
    val remoteUrl: String?,
    val publishedAt: Instant?,
)

/** A post live on an account, as the platform lists it for the import. */
data class RemotePublication(
    val remoteId: String,
    val remoteUrl: String?,
    val publishedAt: Instant,
    val caption: String,
    val title: String? = null,
)
