package me.nathanfallet.reelay.infrastructure.messaging

import me.nathanfallet.reelay.domain.services.JobQueue

/** [JobQueue] on RabbitMQ: one message per job, the routing key names the job, the body is the id. */
class RabbitMQJobQueue(
    private val messageBroker: MessageBroker,
) : JobQueue {

    override suspend fun enqueuePublish(publicationId: Long) =
        messageBroker.publish(Messaging.EXCHANGE, Messaging.ROUTING_PUBLISH, publicationId.toString())

    override suspend fun enqueueSnapshot(publicationId: Long) =
        messageBroker.publish(Messaging.EXCHANGE, Messaging.ROUTING_SNAPSHOT, publicationId.toString())

    override suspend fun enqueueComments(publicationId: Long) =
        messageBroker.publish(Messaging.EXCHANGE, Messaging.ROUTING_COMMENTS, publicationId.toString())

    override suspend fun enqueueTokenRefresh(accountId: Long) =
        messageBroker.publish(Messaging.EXCHANGE, Messaging.ROUTING_REFRESH_TOKENS, accountId.toString())

    override suspend fun enqueueImport(accountId: Long) =
        messageBroker.publish(Messaging.EXCHANGE, Messaging.ROUTING_IMPORT, accountId.toString())

}
