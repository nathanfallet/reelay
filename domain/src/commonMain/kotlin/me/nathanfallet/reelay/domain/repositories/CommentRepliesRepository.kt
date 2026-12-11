package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.comments.CommentReply
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.ReplyKind
import kotlin.time.Instant

/** What reelay sent in answer to comments. */
interface CommentRepliesRepository {

    suspend fun create(
        commentId: Long,
        publicationId: Long,
        kind: ReplyKind,
        text: String,
        triggerId: Long?,
        createdAt: Instant,
    ): CommentReply

    suspend fun complete(id: Long, status: DeliveryStatus, remoteId: String?, error: String?): CommentReply?

    suspend fun listByComment(commentId: Long): List<CommentReply>

    suspend fun listByComments(commentIds: Collection<Long>): Map<Long, List<CommentReply>>

    /** Whether a private reply was already sent (or is being sent) for this comment: platforms allow only one. */
    suspend fun hasPrivateReply(commentId: Long): Boolean

    /** The latest replies, newest first. */
    suspend fun list(kind: ReplyKind?, limit: Int, offset: Int): List<CommentReply>

}
