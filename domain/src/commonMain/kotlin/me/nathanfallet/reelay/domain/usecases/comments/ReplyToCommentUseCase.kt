package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentReply

/**
 * Answers a comment, publicly or [privately] (a DM to its author: once per comment, within 7 days of
 * it). The returned reply says whether it was sent, or why not. Null for an unknown comment.
 */
interface ReplyToCommentUseCase {

    suspend operator fun invoke(commentId: Long, text: String, privately: Boolean = false): CommentReply?

}

/** An answer the platform rules do not allow (a second DM, a too old comment, an empty text). */
class ReplyNotAllowedException(message: String) : IllegalArgumentException(message)
