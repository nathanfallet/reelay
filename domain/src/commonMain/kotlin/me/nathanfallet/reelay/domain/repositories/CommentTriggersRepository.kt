package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.comments.CommentTrigger
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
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
    )

    /** The DM journal, newest first, optionally for one post. */
    suspend fun listDeliveries(postId: Long?, limit: Int, offset: Int): List<TriggerDelivery>

}
