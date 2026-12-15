package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.models.comments.CommentNotification

/** Queues the comments a platform pushed (webhook), so the request is answered at once. */
interface QueueCommentNotificationsUseCase {

    suspend operator fun invoke(notifications: List<CommentNotification>): Int

}

/**
 * Handles one pushed comment: stored and answered by the post's triggers right away, exactly as a
 * poll would (a comment reelay already has is skipped, so the next poll never answers it twice).
 * Returns false when reelay has no live publication for that media.
 */
interface ReceiveCommentNotificationUseCase {

    suspend operator fun invoke(notification: CommentNotification): Boolean

}
