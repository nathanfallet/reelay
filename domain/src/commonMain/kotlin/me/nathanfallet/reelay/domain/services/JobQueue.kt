package me.nathanfallet.reelay.domain.services

import me.nathanfallet.reelay.domain.models.comments.CommentNotification

/**
 * Hands background work to the worker (RabbitMQ). Every job is idempotent: queuing one twice is
 * harmless, because the use cases re-check the state before doing anything.
 */
interface JobQueue {

    suspend fun enqueuePublish(publicationId: Long)

    suspend fun enqueueSnapshot(publicationId: Long)

    suspend fun enqueueComments(publicationId: Long)

    suspend fun enqueueTokenRefresh(accountId: Long)

    suspend fun enqueueImport(accountId: Long)

    suspend fun enqueueAccountSnapshot(accountId: Long)

    suspend fun enqueueWatchRead(watchedAccountId: Long)

    suspend fun enqueueCommentNotification(notification: CommentNotification)

}
