package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.repositories.CommentRepliesRepository
import me.nathanfallet.reelay.domain.repositories.CommentTriggersRepository
import me.nathanfallet.reelay.domain.repositories.CommentsRepository
import me.nathanfallet.reelay.domain.services.CommentResponder
import me.nathanfallet.reelay.domain.services.platforms.PlatformSession
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * What happens to comments read from a platform, whether a poll fetched them or a webhook pushed one:
 * stored once (known ones are skipped), the account's own answers mark their parent as replied, and
 * the post's triggers answer the new ones (one DM per person per post, journaled).
 */
class CommentIngestor(
    private val commentsRepository: CommentsRepository,
    private val commentRepliesRepository: CommentRepliesRepository,
    private val commentTriggersRepository: CommentTriggersRepository,
    private val commentResponder: CommentResponder,
    private val clock: Clock = Clock.System,
) {

    /** Stores [remote] and answers what is new; returns the comments seen for the first time. */
    suspend fun ingest(publication: Publication, session: PlatformSession, remote: List<RemoteComment>): List<Comment> {
        val now = clock.now()
        fun isOwn(comment: RemoteComment) =
            (comment.authorRemoteId != null && comment.authorRemoteId == session.account.remoteId) ||
                comment.authorUsername.equals(session.account.username, ignoreCase = true)

        val fresh = commentsRepository.insertNew(publication.id, publication.accountId, remote, now) {
            if (isOwn(it)) CommentReplyState.OWN else CommentReplyState.UNANSWERED
        }
        val answered = remote.filter { isOwn(it) }.mapNotNull { it.parentRemoteId }
        if (answered.isNotEmpty()) commentsRepository.markRepliedByRemoteIds(publication.id, answered, now)

        // A comment the account already answered in the app needs no automatic DM.
        val waiting = fresh.filter { it.replyState == CommentReplyState.UNANSWERED && it.remoteId !in answered }
        runTriggers(publication, session, waiting)
        return fresh
    }

    /** Fires the post's active triggers on new comments: one DM per person per post, journaled. */
    private suspend fun runTriggers(publication: Publication, session: PlatformSession, fresh: List<Comment>) {
        if (fresh.isEmpty() || Capability.PRIVATE_REPLY !in session.adapter.capabilities) return
        val triggers = commentTriggersRepository.listByPost(publication.postId).filter { it.active }
        if (triggers.isEmpty()) return
        for (comment in fresh.sortedBy { it.postedAt }) {
            val trigger = triggers.firstOrNull { it.matches(comment.text) } ?: continue
            deliver(trigger, comment, publication, session)
        }
    }

    private suspend fun deliver(trigger: CommentTrigger, comment: Comment, publication: Publication, session: PlatformSession) {
        val now = clock.now()
        // Platforms only allow a private reply to a recent comment, and only one per comment.
        if (comment.postedAt < now - PRIVATE_REPLY_WINDOW) return
        if (commentRepliesRepository.hasPrivateReply(comment.id)) return
        val recipientKey = comment.authorRemoteId ?: comment.authorUsername?.let { "username:${it.lowercase()}" } ?: return

        val delivery = commentTriggersRepository.reserveDelivery(
            triggerId = trigger.id,
            postId = publication.postId,
            publicationId = publication.id,
            commentId = comment.id,
            recipientKey = recipientKey,
            recipientUsername = comment.authorUsername,
            hasPublicReply = trigger.publicReply != null,
            createdAt = now,
        ) ?: return // This person already got this post's message.

        val sent = commentResponder.sendTracked(session, comment, ReplyKind.PRIVATE_DM, trigger.dmMessage, trigger.id)
        val dm = sent.reply
        val public = trigger.publicReply
            ?.takeIf { dm.status == DeliveryStatus.SENT && Capability.REPLY_TO_COMMENT in session.adapter.capabilities }
            ?.let { commentResponder.send(session, comment, ReplyKind.PUBLIC, it, trigger.id) }
        commentTriggersRepository.updateDelivery(
            id = delivery.id,
            dmStatus = dm.status,
            dmError = dm.error,
            publicReplyStatus = public?.status ?: if (trigger.publicReply != null) DeliveryStatus.FAILED else null,
            publicReplyError = public?.error ?: if (trigger.publicReply != null && public == null) "Not sent: the DM failed." else null,
            updatedAt = clock.now(),
            dmMessageId = dm.remoteId,
            dmRecipientId = sent.recipientRemoteId,
        )
    }

    companion object {
        val PRIVATE_REPLY_WINDOW = 7.days
    }

}
