package me.nathanfallet.reelay.infrastructure.di

import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import me.nathanfallet.reelay.domain.services.HealthService
import me.nathanfallet.reelay.infrastructure.database.*
import me.nathanfallet.reelay.infrastructure.database.repositories.SettingsDatabaseRepository
import me.nathanfallet.reelay.infrastructure.health.InfrastructureHealthService
import me.nathanfallet.reelay.infrastructure.messaging.MessageBroker
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQFactory
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQFactoryImpl
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQMessageBroker
import me.nathanfallet.reelay.infrastructure.messaging.handlers.JobsHandler
import me.nathanfallet.reelay.infrastructure.observability.TelemetryFactory
import me.nathanfallet.reelay.infrastructure.observability.TelemetryFactoryImpl
import me.nathanfallet.reelay.infrastructure.secrets.EncryptionKeyLoader
import me.nathanfallet.reelay.infrastructure.secrets.SecretCipher
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin module for infrastructure-related dependencies: the database, the message broker, the secret
 * sealing, and the repository implementations.
 */
val Application.infrastructureModule: Module
    get() {
        val application = this
        val config = application.environment.config
        return module {
            // Telemetry (OpenTelemetry, configured by the OTEL_* environment variables)
            single<TelemetryFactory> {
                val environment = config.property("ktor.environment").getString()
                TelemetryFactoryImpl(enabled = environment != "test", environment = environment)
            }

            // Database
            single {
                DatabaseConfig(
                    protocol = config.property("database.protocol").getString(),
                    name = config.property("database.name").getString(),
                    directory = config.property("database.directory").getString(),
                    host = config.property("database.host").getString(),
                    port = config.property("database.port").getString().toIntOrNull() ?: 3306,
                    user = config.property("database.user").getString(),
                    password = config.property("database.password").getString(),
                )
            }
            single<DatabaseFactory> {
                val databaseConfig = get<DatabaseConfig>()
                when (databaseConfig.protocol) {
                    "mysql" -> MySQLDatabaseFactory(databaseConfig, get<TelemetryFactory>().getOpenTelemetry())
                    "h2" -> H2DatabaseFactory(databaseConfig)
                    else -> throw IllegalArgumentException("Unsupported database protocol: ${databaseConfig.protocol}")
                }
            }
            single<TransactionManager> { TransactionManagerImpl(get()) }

            // Secrets: the key comes from the environment (or a generated local file), never the database.
            single {
                SecretCipher(
                    EncryptionKeyLoader.load(
                        configuredKey = config.property("security.encryptionKey").getString(),
                        keyFile = config.property("security.keyFile").getString(),
                    )
                )
            }

            single<HealthService> {
                InfrastructureHealthService(
                    databaseFactory = get(),
                    rabbitMQFactory = get(),
                    // Same switch as configureMessageBroker, which never starts the broker under test.
                    messagingEnabled = config.property("ktor.environment").getString() != "test",
                )
            }

            // Message broker (RabbitMQ via kourier) — the Application is the connection's scope
            single<RabbitMQFactory> {
                RabbitMQFactoryImpl(
                    coroutineScope = application,
                    host = config.property("rabbitmq.host").getString(),
                    port = config.property("rabbitmq.port").getString().toIntOrNull() ?: 5672,
                    user = config.property("rabbitmq.user").getString(),
                    password = config.property("rabbitmq.password").getString(),
                    tracer = get<TelemetryFactory>().getTracer(),
                )
            }
            single<MessageBroker> { RabbitMQMessageBroker(get()) }
            single { JobsHandler(emptyMap()) }

            // Outbound HTTP, shared by the platform adapters
            single {
                HttpClient(CIO) {
                    install(ContentNegotiation) { json(Serialization.json) }
                }
            }

            // Repositories
            single<SettingsRepository> { SettingsDatabaseRepository(get(), get()) }
        }
    }
