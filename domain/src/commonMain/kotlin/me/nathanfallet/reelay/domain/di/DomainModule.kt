package me.nathanfallet.reelay.domain.di

import me.nathanfallet.reelay.domain.services.CommentResponder
import me.nathanfallet.reelay.domain.services.PublicationDispatcher
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.accounts.*
import me.nathanfallet.reelay.domain.usecases.alerts.*
import me.nathanfallet.reelay.domain.usecases.comments.*
import me.nathanfallet.reelay.domain.usecases.media.*
import me.nathanfallet.reelay.domain.usecases.metrics.*
import me.nathanfallet.reelay.domain.usecases.posts.*
import me.nathanfallet.reelay.domain.usecases.publications.*
import me.nathanfallet.reelay.domain.usecases.settings.*
import me.nathanfallet.reelay.domain.usecases.watch.*
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin module for domain layer dependencies: the use cases that hold reelay's business rules. Their
 * repositories and platform adapters are bound by the infrastructure module, which Koin resolves
 * across modules.
 */
val domainModule: Module = module {
    // Settings
    single { RuntimeSettings(get()) }
    single<ListSettingsUseCase> { ListSettingsUseCaseImpl(get()) }
    single<UpdateSettingsUseCase> { UpdateSettingsUseCaseImpl(get()) }

    // Media
    single<UploadMediaUseCase> { UploadMediaUseCaseImpl(get(), get()) }
    single<ListMediaUseCase> { ListMediaUseCaseImpl(get()) }
    single<GetMediaUseCase> { GetMediaUseCaseImpl(get()) }
    single<DeleteMediaUseCase> { DeleteMediaUseCaseImpl(get(), get(), get()) }
    single<OpenMediaLinkUseCase> { OpenMediaLinkUseCaseImpl(get(), get()) }
    single<ImportMediaUseCase> { ImportMediaUseCaseImpl(get(), get()) }

    // Accounts
    single<ListAccountsUseCase> { ListAccountsUseCaseImpl(get()) }
    single<GetAccountUseCase> { GetAccountUseCaseImpl(get()) }
    single<UpdateAccountCadenceUseCase> { UpdateAccountCadenceUseCaseImpl(get()) }
    single<DeleteAccountUseCase> { DeleteAccountUseCaseImpl(get()) }
    single<ListPlatformsUseCase> { ListPlatformsUseCaseImpl(get()) }
    single<StartAccountConnectionUseCase> { StartAccountConnectionUseCaseImpl(get(), get()) }
    single<CompleteAccountConnectionUseCase> { CompleteAccountConnectionUseCaseImpl(get(), get(), get()) }
    single<RefreshAccountTokensUseCase> { RefreshAccountTokensUseCaseImpl(get(), get(), get()) }
    single<DispatchDueTokenRefreshesUseCase> { DispatchDueTokenRefreshesUseCaseImpl(get(), get()) }

    // Publishing
    single { PublicationDispatcher(get(), get()) }
    single<CheckCadenceUseCase> { CheckCadenceUseCaseImpl(get(), get(), get()) }
    single { PostPlanner(get(), get(), get(), get()) }
    single<CreatePostUseCase> { CreatePostUseCaseImpl(get(), get(), get(), get()) }
    single<UpdatePostUseCase> { UpdatePostUseCaseImpl(get(), get(), get(), get()) }
    single<CancelPostUseCase> { CancelPostUseCaseImpl(get(), get()) }
    single<DeletePostUseCase> { DeletePostUseCaseImpl(get(), get()) }
    single<GetPostUseCase> { GetPostUseCaseImpl(get(), get()) }
    single<ListPostsUseCase> { ListPostsUseCaseImpl(get(), get()) }
    single<PublishPublicationUseCase> { PublishPublicationUseCaseImpl(get(), get(), get(), get(), get(), get(), get(), get()) }
    single<RetryPublicationUseCase> { RetryPublicationUseCaseImpl(get(), get(), get()) }
    single<DispatchDuePublicationsUseCase> { DispatchDuePublicationsUseCaseImpl(get()) }
    single<RegisterManualPublicationUseCase> { RegisterManualPublicationUseCaseImpl(get(), get(), get(), get()) }
    single<ImportPublishedUseCase> { ImportPublishedUseCaseImpl(get(), get(), get(), get(), get()) }
    single<DispatchDueImportsUseCase> { DispatchDueImportsUseCaseImpl(get(), get(), get()) }
    single<QueueImportUseCase> { QueueImportUseCaseImpl(get(), get()) }

    // Metrics and alerts
    single { PlatformSessions(get(), get()) }
    single<DetectThrottlingUseCase> { DetectThrottlingUseCaseImpl(get(), get(), get(), get(), get()) }
    single<CaptureRetentionUseCase> { CaptureRetentionUseCaseImpl(get(), get(), get(), get(), get(), get()) }
    single<ListRetentionCurvesUseCase> { ListRetentionCurvesUseCaseImpl(get()) }
    single<CaptureSnapshotUseCase> { CaptureSnapshotUseCaseImpl(get(), get(), get(), get(), get(), get(), get()) }
    single<DispatchDueSnapshotsUseCase> { DispatchDueSnapshotsUseCaseImpl(get(), get()) }
    single<GetPublicationMetricsUseCase> { GetPublicationMetricsUseCaseImpl(get()) }
    single { PublicationStatsAssembler(get(), get(), get()) }
    single<ListPublicationStatsUseCase> { ListPublicationStatsUseCaseImpl(get(), get()) }
    single<TopPublicationsUseCase> { TopPublicationsUseCaseImpl(get(), get()) }
    single<ComparePublicationsUseCase> { ComparePublicationsUseCaseImpl(get(), get(), get()) }
    single<ListAlertsUseCase> { ListAlertsUseCaseImpl(get()) }
    single<AcknowledgeAlertUseCase> { AcknowledgeAlertUseCaseImpl(get()) }

    // Comments
    single { CommentResponder(get(), get()) }
    single<PollCommentsUseCase> { PollCommentsUseCaseImpl(get(), get(), get(), get(), get(), get(), get(), get()) }
    single<DispatchDueCommentPollsUseCase> { DispatchDueCommentPollsUseCaseImpl(get(), get()) }
    single { CommentIngestor(get(), get(), get(), get()) }
    single<QueueCommentNotificationsUseCase> { QueueCommentNotificationsUseCaseImpl(get()) }
    single<ReceiveCommentNotificationUseCase> { ReceiveCommentNotificationUseCaseImpl(get(), get(), get()) }
    single<RecordDmSeenUseCase> { RecordDmSeenUseCaseImpl(get()) }
    single<DispatchDueAccountSnapshotsUseCase> { DispatchDueAccountSnapshotsUseCaseImpl(get(), get(), get()) }
    single<CaptureAccountSnapshotUseCase> { CaptureAccountSnapshotUseCaseImpl(get(), get(), get()) }
    single<ListAccountSnapshotsUseCase> { ListAccountSnapshotsUseCaseImpl(get()) }
    single { PerformanceAnalytics(get(), get(), get(), get(), get(), get()) }
    single<GetAccountsOverviewUseCase> { get<PerformanceAnalytics>() }
    single<ListPostPerformanceUseCase> { get<PerformanceAnalytics>() }
    single<GetViewsCurveUseCase> { get<PerformanceAnalytics>() }
    single { AccountWatchAnalytics(get(), get()) }
    single<ListWatchedAccountsUseCase> { get<AccountWatchAnalytics>() }
    single<GetWatchedAccountUseCase> { get<AccountWatchAnalytics>() }
    single<FindOutliersUseCase> { get<AccountWatchAnalytics>() }
    single<GetWatchedVideoUseCase> { get<AccountWatchAnalytics>() }
    single { AccountWatchReader(get(), get(), get(), get(), get(), get(), get<AccountWatchAnalytics>()) }
    single<FollowAccountUseCase> { get<AccountWatchReader>() }
    single<ReadWatchedAccountUseCase> { get<AccountWatchReader>() }
    single<DispatchDueWatchReadsUseCase> { get<AccountWatchReader>() }
    single<UnfollowAccountUseCase> { UnfollowAccountUseCaseImpl(get()) }
    single<ListCommentsUseCase> { ListCommentsUseCaseImpl(get(), get()) }
    single<ReplyToCommentUseCase> { ReplyToCommentUseCaseImpl(get(), get(), get(), get()) }
    single<SetCommentIgnoredUseCase> { SetCommentIgnoredUseCaseImpl(get()) }
    single<CreateCommentTriggerUseCase> { CreateCommentTriggerUseCaseImpl(get(), get(), get(), get()) }
    single<ListCommentTriggersUseCase> { ListCommentTriggersUseCaseImpl(get()) }
    single<SetCommentTriggerActiveUseCase> { SetCommentTriggerActiveUseCaseImpl(get()) }
    single<DeleteCommentTriggerUseCase> { DeleteCommentTriggerUseCaseImpl(get()) }
    single<ListTriggerDeliveriesUseCase> { ListTriggerDeliveriesUseCaseImpl(get()) }
}
