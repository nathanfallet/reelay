package me.nathanfallet.reelay.infrastructure.config

import io.ktor.server.application.*
import kotlinx.coroutines.runBlocking
import me.nathanfallet.reelay.infrastructure.messaging.MessageBroker
import me.nathanfallet.reelay.infrastructure.messaging.Messaging
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQFactory
import me.nathanfallet.reelay.infrastructure.messaging.handlers.JobsHandler
import me.nathanfallet.reelay.infrastructure.scheduling.Scheduler
import org.koin.ktor.ext.get
import org.koin.ktor.ext.inject

/**
 * Connects to RabbitMQ, starts the in-process consumer, then the scheduler that feeds it. Same JVM as the HTTP server — a single
 * `docker compose up -d` + `./gradlew :app:run` runs the API, the web UI, the MCP server and the worker.
 */
fun Application.configureMessageBroker() = runBlocking {
    if (environment.config.property("ktor.environment").getString() == "test") return@runBlocking
    val rabbitMQFactory by inject<RabbitMQFactory>()
    rabbitMQFactory.initialize()
    val messageBroker by inject<MessageBroker>()
    messageBroker.startConsuming(Messaging.QUEUE, get<JobsHandler>())
    get<Scheduler>().start(this@configureMessageBroker)
}
