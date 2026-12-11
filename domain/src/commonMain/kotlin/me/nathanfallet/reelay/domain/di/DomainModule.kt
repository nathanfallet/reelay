package me.nathanfallet.reelay.domain.di

import me.nathanfallet.reelay.domain.services.PublicationDispatcher
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.accounts.*
import me.nathanfallet.reelay.domain.usecases.media.*
import me.nathanfallet.reelay.domain.usecases.posts.*
import me.nathanfallet.reelay.domain.usecases.publications.*
import me.nathanfallet.reelay.domain.usecases.settings.*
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

    // Accounts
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
}
