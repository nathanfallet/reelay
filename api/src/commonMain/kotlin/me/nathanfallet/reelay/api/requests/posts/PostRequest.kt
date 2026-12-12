package me.nathanfallet.reelay.api.requests.posts

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * A post's content, time and accounts. [mediaIds] in display order: one video is a reel / short,
 * several media make a carousel. [scheduledAt] null publishes right away. [accountIds]: on creation,
 * empty makes a draft; on update, null keeps the current accounts. [trialReel] is MANUAL or
 * SS_PERFORMANCE (Instagram trial reel), null for a regular reel.
 */
@Serializable
data class PostRequest(
    val title: String? = null,
    val caption: String,
    val hashtags: List<String> = emptyList(),
    val mediaIds: List<Long>,
    val coverMediaId: Long? = null,
    val thumbOffsetMs: Long? = null,
    val aiGenerated: Boolean = false,
    val trialReel: String? = null,
    val shareToFeed: Boolean = true,
    val scheduledAt: Instant? = null,
    val accountIds: List<Long>? = null,
)

/** A comment-to-DM trigger: a comment containing [keyword] gets [dmMessage], and optionally [publicReply]. */
@Serializable
data class TriggerRequest(
    val keyword: String,
    val dmMessage: String,
    val publicReply: String? = null,
)

/** Pauses or resumes a trigger. */
@Serializable
data class SetTriggerActiveRequest(val active: Boolean)

/** A publication made by hand: the account and the post's URL (or id) on the platform. */
@Serializable
data class ManualPublicationRequest(
    val accountId: Long,
    val reference: String,
)
