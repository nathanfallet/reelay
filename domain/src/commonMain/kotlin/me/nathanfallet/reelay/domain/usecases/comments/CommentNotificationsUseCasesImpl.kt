package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentNotification
import me.nathanfallet.reelay.domain.models.comments.DmSeen
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.CommentTriggersRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.JobQueue
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions

class QueueCommentNotificationsUseCaseImpl(
    private val jobQueue: JobQueue,
) : QueueCommentNotificationsUseCase {

    override suspend fun invoke(notifications: List<CommentNotification>): Int {
        notifications.forEach { jobQueue.enqueueCommentNotification(it) }
        return notifications.size
    }

}

class ReceiveCommentNotificationUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val platformSessions: PlatformSessions,
    private val ingestor: CommentIngestor,
) : ReceiveCommentNotificationUseCase {

    override suspend fun invoke(notification: CommentNotification): Boolean {
        val publication = publicationsRepository.findByRemoteId(notification.platform, notification.mediaRemoteId)
            ?.takeIf { it.state == PublicationState.PUBLISHED }
            ?: return false
        val session = try {
            platformSessions.open(publication.accountId, Capability.READ_COMMENTS)
        } catch (e: PlatformException) {
            // A disconnected account: the next poll records why.
            return false
        }
        ingestor.ingest(publication, session, listOf(notification.comment))
        return true
    }

}

class RecordDmSeenUseCaseImpl(
    private val commentTriggersRepository: CommentTriggersRepository,
) : RecordDmSeenUseCase {

    override suspend fun invoke(receipts: List<DmSeen>): Int = receipts.sumOf {
        commentTriggersRepository.markDeliveriesSeen(it.recipientId, it.messageId, it.upTo, it.seenAt)
    }

}
