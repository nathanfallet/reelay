package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.models.accounts.OAuthState
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.repositories.OAuthStatesRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.uuid.Uuid

class StartAccountConnectionUseCaseImpl(
    private val platformAdapters: PlatformAdapters,
    private val oAuthStatesRepository: OAuthStatesRepository,
    private val clock: Clock = Clock.System,
) : StartAccountConnectionUseCase {

    override suspend fun invoke(platform: Platform, redirectUri: String): String {
        val adapter = platformAdapters.get(platform)
        if (!adapter.isConfigured()) {
            throw PlatformException.NotConfigured(
                "${platform.label} is not configured yet: set its app credentials on the Settings page first."
            )
        }
        val now = clock.now()
        oAuthStatesRepository.deleteOlderThan(now - 1.hours)
        val state = Uuid.random().toHexString()
        val request = adapter.authorizationRequest(redirectUri, state)
        oAuthStatesRepository.create(OAuthState(state, platform, redirectUri, request.codeVerifier, now))
        return request.url
    }

}
