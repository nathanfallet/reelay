package me.nathanfallet.reelay.domain.testing

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.PublicationDispatcher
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
) {
    val clock = TestClock()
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

    fun adapter(platform: Platform = Platform.INSTAGRAM) = platformAdapters.get(platform) as FakePlatformAdapter
}
