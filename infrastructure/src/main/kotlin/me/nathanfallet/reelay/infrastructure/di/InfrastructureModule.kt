package me.nathanfallet.reelay.infrastructure.di

import me.nathanfallet.reelay.domain.models.comments.CommentNotification
import me.nathanfallet.reelay.domain.usecases.comments.ReceiveCommentNotificationUseCase
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.repositories.*
import me.nathanfallet.reelay.domain.services.HealthService
import me.nathanfallet.reelay.domain.services.JobQueue
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import me.nathanfallet.reelay.domain.usecases.accounts.DispatchDueTokenRefreshesUseCase
import me.nathanfallet.reelay.domain.usecases.accounts.RefreshAccountTokensUseCase
import me.nathanfallet.reelay.domain.usecases.comments.DispatchDueCommentPollsUseCase
import me.nathanfallet.reelay.domain.usecases.comments.PollCommentsUseCase
import me.nathanfallet.reelay.domain.usecases.metrics.CaptureSnapshotUseCase
import me.nathanfallet.reelay.domain.usecases.metrics.DispatchDueSnapshotsUseCase
import me.nathanfallet.reelay.domain.usecases.publications.DispatchDueImportsUseCase
import me.nathanfallet.reelay.domain.usecases.accounts.DispatchDueAccountSnapshotsUseCase
import me.nathanfallet.reelay.domain.usecases.accounts.CaptureAccountSnapshotUseCase
import me.nathanfallet.reelay.domain.usecases.watch.DispatchDueWatchReadsUseCase
import me.nathanfallet.reelay.domain.usecases.watch.ReadWatchedAccountUseCase
import me.nathanfallet.reelay.domain.usecases.publications.DispatchDuePublicationsUseCase
import me.nathanfallet.reelay.domain.usecases.publications.ImportPublishedUseCase
import me.nathanfallet.reelay.domain.usecases.publications.PublishPublicationUseCase
import me.nathanfallet.reelay.domain.services.MediaLinks
import me.nathanfallet.reelay.domain.services.MediaSources
import me.nathanfallet.reelay.domain.services.MediaStorage
import me.nathanfallet.reelay.infrastructure.database.*
import me.nathanfallet.reelay.infrastructure.database.repositories.*
import me.nathanfallet.reelay.infrastructure.health.InfrastructureHealthService
import me.nathanfallet.reelay.infrastructure.media.HttpMediaSources
import me.nathanfallet.reelay.infrastructure.media.LocalMediaStorage
import me.nathanfallet.reelay.infrastructure.media.SignedMediaLinks
import me.nathanfallet.reelay.infrastructure.messaging.MessageBroker
import me.nathanfallet.reelay.infrastructure.messaging.Messaging
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQJobQueue
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQFactory
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQFactoryImpl
import me.nathanfallet.reelay.infrastructure.messaging.RabbitMQMessageBroker
import me.nathanfallet.reelay.infrastructure.messaging.handlers.JobsHandler
import me.nathanfallet.reelay.infrastructure.observability.TelemetryFactory
import me.nathanfallet.reelay.infrastructure.observability.TelemetryFactoryImpl
import me.nathanfallet.reelay.infrastructure.platforms.instagram.InstagramAdapter
import me.nathanfallet.reelay.infrastructure.platforms.tiktok.TikTokAdapter
import me.nathanfallet.reelay.infrastructure.platforms.youtube.YouTubeAdapter
import me.nathanfallet.reelay.infrastructure.scheduling.Scheduler
import me.nathanfallet.reelay.infrastructure.secrets.EncryptionKey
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
                EncryptionKey(
                    EncryptionKeyLoader.load(
                        configuredKey = config.property("security.encryptionKey").getString(),
                        keyFile = config.property("security.keyFile").getString(),
                    )
                )
            }
            single { SecretCipher(get<EncryptionKey>().bytes) }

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
            single<JobQueue> { RabbitMQJobQueue(get()) }
            single {
                JobsHandler(
                    mapOf(
                        Messaging.ROUTING_PUBLISH to { body -> get<PublishPublicationUseCase>()(body.trim().toLong()) },
                        Messaging.ROUTING_SNAPSHOT to { body -> get<CaptureSnapshotUseCase>()(body.trim().toLong()) },
                        Messaging.ROUTING_COMMENTS to { body -> get<PollCommentsUseCase>()(body.trim().toLong()) },
                        Messaging.ROUTING_REFRESH_TOKENS to { body -> get<RefreshAccountTokensUseCase>()(body.trim().toLong()) },
                        Messaging.ROUTING_IMPORT to { body -> get<ImportPublishedUseCase>()(body.trim().toLong()) },
                        Messaging.ROUTING_ACCOUNT_SNAPSHOT to { body -> get<CaptureAccountSnapshotUseCase>()(body.trim().toLong()) },
                        Messaging.ROUTING_WATCH_READ to { body -> get<ReadWatchedAccountUseCase>()(body.trim().toLong()) },
                        Messaging.ROUTING_COMMENT_NOTIFICATION to { body ->
                            get<ReceiveCommentNotificationUseCase>()(Serialization.json.decodeFromString<CommentNotification>(body))
                        },
                    )
                )
            }
            single {
                Scheduler(
                    mapOf(
                        "publications" to { get<DispatchDuePublicationsUseCase>()() },
                        "snapshots" to { get<DispatchDueSnapshotsUseCase>()() },
                        "comments" to { get<DispatchDueCommentPollsUseCase>()() },
                        "tokens" to { get<DispatchDueTokenRefreshesUseCase>()() },
                        "imports" to { get<DispatchDueImportsUseCase>()() },
                        "accounts" to { get<DispatchDueAccountSnapshotsUseCase>()() },
                        "watch" to { get<DispatchDueWatchReadsUseCase>()() },
                    )
                )
            }

            // Platforms: one adapter per platform, each declaring its capabilities
            single {
                PlatformAdapters(
                    listOf(
                        InstagramAdapter(get(), get()),
                        YouTubeAdapter(get(), get(), get()),
                        TikTokAdapter(get(), get(), get()),
                    )
                )
            }

            // Outbound HTTP, shared by the platform adapters
            single {
                HttpClient(CIO) {
                    install(ContentNegotiation) { json(Serialization.json) }
                    install(HttpTimeout) {
                        connectTimeoutMillis = 15_000
                        // Long enough for a chunk of a video upload.
                        requestTimeoutMillis = 300_000
                    }
                }
            }

            // Media: files on local disk, served to the platforms through signed expiring links
            single<MediaStorage> { LocalMediaStorage(config.property("storage.directory").getString()) }
            single<MediaLinks> { SignedMediaLinks(get<EncryptionKey>().bytes, get()) }
            single<MediaSources> { HttpMediaSources(get()) }

            // Repositories
            single<SettingsRepository> { SettingsDatabaseRepository(get(), get()) }
            single<AccountsRepository> { AccountsDatabaseRepository(get(), get()) }
            single<OAuthStatesRepository> { OAuthStatesDatabaseRepository(get()) }
            single<MediaAssetsRepository> { MediaAssetsDatabaseRepository(get()) }
            single<PostsRepository> { PostsDatabaseRepository(get()) }
            single<PublicationsRepository> { PublicationsDatabaseRepository(get()) }
            single<MetricSnapshotsRepository> { MetricSnapshotsDatabaseRepository(get()) }
            single<RetentionCurvesRepository> { RetentionCurvesDatabaseRepository(get()) }
            single<CommentsRepository> { CommentsDatabaseRepository(get()) }
            single<CommentRepliesRepository> { CommentRepliesDatabaseRepository(get()) }
            single<CommentTriggersRepository> { CommentTriggersDatabaseRepository(get()) }
            single<AlertsRepository> { AlertsDatabaseRepository(get()) }
            single<AccountSnapshotsRepository> { AccountSnapshotsDatabaseRepository(get()) }
            single<WatchedAccountsRepository> { WatchedAccountsDatabaseRepository(get()) }
            single<WatchedVideosRepository> { WatchedVideosDatabaseRepository(get()) }
        }
    }
