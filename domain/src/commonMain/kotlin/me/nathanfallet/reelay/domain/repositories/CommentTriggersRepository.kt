package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.comments.CommentTrigger
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.DeliverySummary
import me.nathanfallet.reelay.domain.models.comments.TriggerDelivery
import kotlin.time.Instant

/** The comment-to-DM triggers and their delivery journal. */
interface CommentTriggersRepository {

    suspend fun get(id: Long): CommentTrigger?

    suspend fun listByPost(postId: Long): List<CommentTrigger>

    suspend fun create(payload: CommentTriggerPayload): CommentTrigger

    suspend fun setActive(id: Long, active: Boolean): CommentTrigger?

    suspend fun delete(id: Long): Boolean

    /**
     * Reserves the delivery for ([postId], [recipientKey]). Null when that person already got this
     * post's message — the once-per-person-per-post guarantee lives in this uniqueness.
     */
    suspend fun reserveDelivery(
        triggerId: Long,
        postId: Long,
        publicationId: Long,
        commentId: Long,
        recipientKey: String,
        recipientUsername: String?,
        hasPublicReply: Boolean,
        createdAt: Instant,
    ): TriggerDelivery?

    suspend fun updateDelivery(
        id: Long,
        dmStatus: DeliveryStatus,
        dmError: String?,
        publicReplyStatus: DeliveryStatus?,
        publicReplyError: String?,
        updatedAt: Instant,
        dmMessageId: String? = null,
        dmRecipientId: String? = null,
    )

    /**
     * Marks as seen at [seenAt] the sent DMs not seen yet that are [messageId], or that went to
     * [recipientId] (by the recipient the platform returned, or the commenter's id) and were sent up to
     * [upTo]. Returns how many were marked.
     */
    suspend fun markDeliveriesSeen(recipientId: String, messageId: String?, upTo: Instant, seenAt: Instant): Int

    /** How many trigger DMs went through for each publication in [publicationIds] (absent: none). */
    suspend fun countSentByPublications(publicationIds: Collection<Long>): Map<Long, Int>

    /** The DMs of [postId] (every post when null), by outcome. */
    suspend fun summarizeDeliveries(postId: Long?): DeliverySummary

    /** The DM journal, newest first, optionally for one post. */
    suspend fun listDeliveries(postId: Long?, limit: Int, offset: Int): List<TriggerDelivery>

}
