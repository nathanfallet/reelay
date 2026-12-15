package me.nathanfallet.reelay.api.responses.posts

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.api.responses.publications.PublicationResponse
import kotlin.time.Instant

/**
 * A post and its publications. [status] sums them up: DRAFT, SCHEDULED, PUBLISHING, AWAITING_CREATOR,
 * PUBLISHED, PARTIALLY_PUBLISHED, FAILED or CANCELLED.
 */
@Serializable
data class PostResponse(
    val id: Long,
    val title: String?,
    val caption: String,
    val hashtags: List<String>,
    val mediaIds: List<Long>,
    val coverMediaId: Long?,
    val thumbOffsetMs: Long?,
    val aiGenerated: Boolean,
    val trialReel: String?,
    val shareToFeed: Boolean,
    val scheduledAt: Instant?,
    val status: String,
    val publications: List<PublicationResponse>,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Serializable
data class PostsResponse(val posts: List<PostResponse>)

/** A comment-to-DM trigger. */
@Serializable
data class TriggerResponse(
    val id: Long,
    val postId: Long,
    val keyword: String,
    val dmMessage: String,
    val publicReply: String?,
    val active: Boolean,
    val createdAt: Instant,
)

@Serializable
data class TriggersResponse(val triggers: List<TriggerResponse>)

/** One line of the DM journal: a trigger that fired for a person, and what was sent. */
@Serializable
data class DeliveryResponse(
    val id: Long,
    val triggerId: Long,
    val postId: Long,
    val publicationId: Long,
    val commentId: Long,
    val recipientUsername: String?,
    val dmStatus: String,
    val dmError: String?,
    val publicReplyStatus: String?,
    val publicReplyError: String?,
    val createdAt: Instant,
    /** When the person opened the DM (Instagram read receipt), null while unknown. */
    val dmSeenAt: Instant? = null,
    /** The DM's id on the platform, as it returned it. */
    val dmMessageId: String? = null,
)

/** The DMs of a post (or of every post), by outcome. */
@Serializable
data class DeliverySummaryResponse(val sent: Int, val failed: Int, val pending: Int, val seen: Int)

@Serializable
data class DeliveriesResponse(
    val deliveries: List<DeliveryResponse>,
    /** Counts over every DM of the post (or of all posts), not only this page. */
    val summary: DeliverySummaryResponse? = null,
)
