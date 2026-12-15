package me.nathanfallet.reelay.domain.services

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.repositories.CommentRepliesRepository
import me.nathanfallet.reelay.domain.repositories.CommentsRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformSession
import kotlin.time.Clock

/**
 * Sends an answer to a comment, publicly or as a private reply, and journals it: the reply is recorded
 * as pending before the platform call, then completed as sent or failed (with the reason). A comment
 * answered successfully is marked as replied.
 */
class CommentResponder(
    private val commentRepliesRepository: CommentRepliesRepository,
    private val commentsRepository: CommentsRepository,
    private val clock: Clock = Clock.System,
) {

    suspend fun send(session: PlatformSession, comment: Comment, kind: ReplyKind, text: String, triggerId: Long?): CommentReply =
        sendTracked(session, comment, kind, text, triggerId).reply

    /** As [send], with the recipient the platform named for a DM (to match its read receipts). */
    suspend fun sendTracked(session: PlatformSession, comment: Comment, kind: ReplyKind, text: String, triggerId: Long?): SentReply {
        val pending = commentRepliesRepository.create(comment.id, comment.publicationId, kind, text, triggerId, clock.now())
        return try {
            val sent = when (kind) {
                ReplyKind.PUBLIC -> SentMessage(session.adapter.replyToComment(session.account, session.tokens, comment.remoteId, text))
                ReplyKind.PRIVATE_DM -> session.adapter.sendPrivateReply(session.account, session.tokens, comment.remoteId, text)
            }
            commentsRepository.updateReplyState(comment.id, CommentReplyState.REPLIED, clock.now())
            SentReply(commentRepliesRepository.complete(pending.id, DeliveryStatus.SENT, sent.messageId, null) ?: pending, sent.recipientId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SentReply(
                commentRepliesRepository.complete(pending.id, DeliveryStatus.FAILED, null, e.message ?: e::class.simpleName) ?: pending,
                null,
            )
        }
    }

}

/** A journaled reply, and the recipient the platform named for a DM. */
data class SentReply(val reply: CommentReply, val recipientRemoteId: String?)
