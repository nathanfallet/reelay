package me.nathanfallet.reelay.infrastructure.messaging.handlers

import dev.kourier.amqp.AMQPResponse
import dev.kourier.amqp.channel.AMQPChannel
import me.nathanfallet.reelay.infrastructure.extensions.handleWithRetryAndDead
import me.nathanfallet.reelay.infrastructure.messaging.MessageHandler
import me.nathanfallet.reelay.infrastructure.messaging.MessageHandlerResult
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

/**
 * Consumes every reelay job and dispatches it by routing key to the matching job, which receives the
 * JSON body. A job that throws is retried through the DLX (5 s apart) up to 5 times, then
 * dead-lettered. Platform rate limits are not retried here: the use cases reschedule them in the
 * database with the delay the platform asked for, and the scheduler queues them again when due.
 */
class JobsHandler(
    private val jobs: Map<String, suspend (body: String) -> Unit>,
) : MessageHandler {

    private val logger = LoggerFactory.getLogger(JobsHandler::class.java)

    override suspend fun invoke(
        channel: AMQPChannel,
        delivery: AMQPResponse.Channel.Message.Delivery,
    ): MessageHandlerResult = channel.handleWithRetryAndDead(delivery, maxXDeathCount = 5, dead = true) {
        val routingKey = delivery.message.routingKey
        val job = jobs[routingKey]
        if (job == null) {
            logger.warn("[jobs] ignoring a message with unknown routing key {}", routingKey)
        } else {
            logger.info("[jobs] {} (attempt {})", routingKey, it.retryCount + 1)
            try {
                job(delivery.message.body.decodeToString())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Retried (then dead-lettered) by the caller: say why, or the failure stays silent.
                logger.warn("[jobs] {} failed (attempt {})", routingKey, it.retryCount + 1, e)
                throw e
            }
        }
        MessageHandlerResult.Success
    }

}
