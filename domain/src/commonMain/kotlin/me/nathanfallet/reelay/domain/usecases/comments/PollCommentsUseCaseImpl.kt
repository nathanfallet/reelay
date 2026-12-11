package me.nathanfallet.reelay.domain.usecases.comments

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.*
import me.nathanfallet.reelay.domain.services.CommentResponder
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformSession
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class PollCommentsUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val commentsRepository: CommentsRepository,
    private val commentRepliesRepository: CommentRepliesRepository,
    private val commentTriggersRepository: CommentTriggersRepository,
    private val accountsRepository: AccountsRepository,
    private val platformSessions: PlatformSessions,
    private val commentResponder: CommentResponder,
    private val runtimeSettings: RuntimeSettings,
    private val clock: Clock = Clock.System,
) : PollCommentsUseCase {

    override suspend fun invoke(publicationId: Long) {
        val publication = publicationsRepository.get(publicationId) ?: return
        if (publication.state != PublicationState.PUBLISHED || publication.remoteId == null) {
            publicationsRepository.setNextCommentsPoll(publication.id, null)
            return
        }
        try {
            val session = platformSessions.open(publication.accountId, Capability.READ_COMMENTS)
            val remote = session.adapter.fetchComments(session.account, session.tokens, publication)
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
            publicationsRepository.setNextCommentsPoll(publication.id, nextPoll(publication))
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.RateLimited) {
            publicationsRepository.setNextCommentsPoll(publication.id, clock.now() + e.retryAfter)
        } catch (e: PlatformException.AuthExpired) {
            accountsRepository.updateStatus(publication.accountId, AccountStatus.NEEDS_REAUTH, e.message)
            publicationsRepository.setNextCommentsPoll(publication.id, clock.now() + 6.hours)
        } catch (e: PlatformException.Rejected) {
            publicationsRepository.setNextCommentsPoll(publication.id, null)
        } catch (e: PlatformException.Unsupported) {
            publicationsRepository.setNextCommentsPoll(publication.id, null)
        } catch (e: Exception) {
            publicationsRepository.setNextCommentsPoll(publication.id, clock.now() + interval())
        }
    }

    private suspend fun interval() = runtimeSettings.int(Setting.COMMENTS_POLL_MINUTES).coerceAtLeast(1).minutes

    private suspend fun nextPoll(publication: Publication): Instant? {
        val now = clock.now()
        val age = now - (publication.publishedAt ?: now)
        if (age > runtimeSettings.int(Setting.COMMENTS_MAX_AGE_DAYS).days) return null
        return now + interval() * if (age < 2.days) 1 else 6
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

        val dm = commentResponder.send(session, comment, ReplyKind.PRIVATE_DM, trigger.dmMessage, trigger.id)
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
        )
    }

    companion object {
        val PRIVATE_REPLY_WINDOW = 7.days
    }

}
