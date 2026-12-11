package me.nathanfallet.reelay.domain.di

import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.media.*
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
}
