package me.nathanfallet.reelay.domain.testing

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.CommentResponder
import me.nathanfallet.reelay.domain.services.PublicationDispatcher
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import me.nathanfallet.reelay.domain.usecases.accounts.CaptureAccountSnapshotUseCaseImpl
import me.nathanfallet.reelay.domain.usecases.accounts.DispatchDueAccountSnapshotsUseCaseImpl
import me.nathanfallet.reelay.domain.usecases.accounts.ListAccountSnapshotsUseCaseImpl
import me.nathanfallet.reelay.domain.usecases.alerts.DetectThrottlingUseCaseImpl
import me.nathanfallet.reelay.domain.usecases.comments.*
import me.nathanfallet.reelay.domain.usecases.metrics.CaptureRetentionUseCaseImpl
import me.nathanfallet.reelay.domain.usecases.metrics.PerformanceAnalytics
import me.nathanfallet.reelay.domain.usecases.metrics.PublicationStatsAssembler
import me.nathanfallet.reelay.domain.usecases.metrics.CaptureSnapshotUseCaseImpl
import me.nathanfallet.reelay.domain.usecases.metrics.DispatchDueSnapshotsUseCaseImpl
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import me.nathanfallet.reelay.domain.usecases.posts.*
import me.nathanfallet.reelay.domain.usecases.publications.*
import me.nathanfallet.reelay.domain.usecases.settings.FakeSettingsRepository

/** The publishing use cases wired on in-memory fakes, with a hand-driven clock. */
class PublishingFixture(
    adapters: List<PlatformAdapter> = listOf(FakePlatformAdapter()),
    settings: Map<Setting, String> = emptyMap(),
    val clock: TestClock = TestClock(),
) {
    val accounts = FakeAccountsRepository(clock)
    val media = FakeMediaAssetsRepository(clock)
    val posts = FakePostsRepository(clock)
    val publications = FakePublicationsRepository(clock)
    val alerts = FakeAlertsRepository()
    val jobs = FakeJobQueue()
    val platformAdapters = PlatformAdapters(adapters)
    val runtimeSettings = RuntimeSettings(FakeSettingsRepository(settings))
    val dispatcher = PublicationDispatcher(publications, jobs, clock)

    val checkCadence = CheckCadenceUseCaseImpl(accounts, publications, runtimeSettings)
    val planner = PostPlanner(media, accounts, platformAdapters, checkCadence)
    val createPost = CreatePostUseCaseImpl(posts, publications, planner, dispatcher, clock)
    val updatePost = UpdatePostUseCaseImpl(posts, publications, planner, dispatcher, clock)
    val cancelPost = CancelPostUseCaseImpl(posts, publications, clock)
    val deletePost = DeletePostUseCaseImpl(posts, publications)
    val publish = PublishPublicationUseCaseImpl(
        publications, posts, accounts, media, alerts, platformAdapters, FakeMediaLinks(), runtimeSettings, clock,
    )
    val retry = RetryPublicationUseCaseImpl(publications, checkCadence, dispatcher, clock)
    val dispatchDue = DispatchDuePublicationsUseCaseImpl(dispatcher)

    val snapshots = FakeMetricSnapshotsRepository()
    val comments = FakeCommentsRepository()
    val replies = FakeCommentRepliesRepository()
    val triggers = FakeCommentTriggersRepository(clock)
    val sessions = PlatformSessions(accounts, platformAdapters)
    val responder = CommentResponder(replies, comments, clock)
    val detectThrottling = DetectThrottlingUseCaseImpl(publications, snapshots, accounts, alerts, runtimeSettings, clock)
    val retentionCurves = FakeRetentionCurvesRepository()
    val captureRetention = CaptureRetentionUseCaseImpl(publications, posts, media, retentionCurves, platformAdapters, sessions, clock)
    val captureSnapshot = CaptureSnapshotUseCaseImpl(publications, snapshots, accounts, sessions, detectThrottling, runtimeSettings, captureRetention, clock)
    val dispatchSnapshots = DispatchDueSnapshotsUseCaseImpl(publications, jobs, clock)
    val pollComments = PollCommentsUseCaseImpl(publications, comments, replies, triggers, accounts, sessions, responder, runtimeSettings, clock)
    val receiveCommentNotification = ReceiveCommentNotificationUseCaseImpl(
        publications, sessions, CommentIngestor(comments, replies, triggers, responder, clock),
    )
    val queueCommentNotifications = QueueCommentNotificationsUseCaseImpl(jobs)
    val recordDmSeen = RecordDmSeenUseCaseImpl(triggers)
    val accountSnapshots = FakeAccountSnapshotsRepository()
    val dispatchAccountSnapshots = DispatchDueAccountSnapshotsUseCaseImpl(accounts, platformAdapters, jobs, clock)
    val captureAccountSnapshot = CaptureAccountSnapshotUseCaseImpl(accounts, accountSnapshots, sessions, clock)
    val listAccountSnapshots = ListAccountSnapshotsUseCaseImpl(accountSnapshots, clock)
    val watchedAccounts = FakeWatchedAccountsRepository()
    val watchedVideos = FakeWatchedVideosRepository().also { videos -> watchedAccounts.onDelete = videos::deleteAccount }
    val watchAnalytics = me.nathanfallet.reelay.domain.usecases.watch.AccountWatchAnalytics(watchedAccounts, watchedVideos, clock)
    val watchReader = me.nathanfallet.reelay.domain.usecases.watch.AccountWatchReader(
        watchedAccounts, watchedVideos, accounts, platformAdapters, sessions, jobs, watchAnalytics, clock,
    )
    val unfollow = me.nathanfallet.reelay.domain.usecases.watch.UnfollowAccountUseCaseImpl(watchedAccounts)
    val performance = PerformanceAnalytics(publications, snapshots, accounts, accountSnapshots, triggers, PublicationStatsAssembler(posts, accounts, snapshots), clock)
    val listDeliveries = ListTriggerDeliveriesUseCaseImpl(triggers)
    val dispatchCommentPolls = DispatchDueCommentPollsUseCaseImpl(publications, jobs, clock)
    val replyToComment = ReplyToCommentUseCaseImpl(comments, replies, sessions, responder, clock)
    val setIgnored = SetCommentIgnoredUseCaseImpl(comments, clock)
    val createTrigger = CreateCommentTriggerUseCaseImpl(posts, publications, triggers, platformAdapters)
    val registerManual = RegisterManualPublicationUseCaseImpl(posts, accounts, publications, sessions, clock)
    val importPublished = ImportPublishedUseCaseImpl(accounts, posts, publications, sessions, runtimeSettings, clock)
    val dispatchImports = DispatchDueImportsUseCaseImpl(accounts, platformAdapters, jobs, clock)
    val queueImport = QueueImportUseCaseImpl(accounts, jobs, clock)

    /** A post live on [account] since now, as the publish job leaves it. */
    suspend fun livePublication(account: me.nathanfallet.reelay.domain.models.accounts.Account): me.nathanfallet.reelay.domain.models.publications.Publication {
        val post = posts.create(me.nathanfallet.reelay.domain.models.posts.PostPayload(caption = "x", mediaIds = listOf(media.video().id)))
        val publication = publications.create(
            post.id, account.id, account.platform, me.nathanfallet.reelay.domain.models.publications.PublicationMethod.API_DIRECT,
            me.nathanfallet.reelay.domain.models.publications.PublicationState.PUBLISHED, clock.now,
        )
        return publications.update(
            publication.copy(remoteId = "media-${publication.id}", publishedAt = clock.now, nextSnapshotAt = clock.now + kotlin.time.Duration.parse("1h"))
        )
    }

    fun adapter(platform: Platform = Platform.INSTAGRAM) = platformAdapters.get(platform) as FakePlatformAdapter
}
