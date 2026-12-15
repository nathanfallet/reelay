package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.OAuthStatesRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

class CompleteAccountConnectionUseCaseImpl(
    private val platformAdapters: PlatformAdapters,
    private val oAuthStatesRepository: OAuthStatesRepository,
    private val accountsRepository: AccountsRepository,
    private val clock: Clock = Clock.System,
) : CompleteAccountConnectionUseCase {

    override suspend fun invoke(platform: Platform, state: String, code: String): List<Account> {
        val now = clock.now()
        val started = oAuthStatesRepository.consume(state)
        if (started == null || started.platform != platform || started.createdAt < now - 1.hours) {
            throw InvalidOAuthStateException()
        }
        val adapter = platformAdapters.get(platform)
        val connected = adapter.completeAuthorization(code, started.redirectUri, started.codeVerifier)
        return connected.map {
            accountsRepository.upsertConnected(platform, it, adapter.nextTokenRefresh(it.tokens, now)).also { account ->
                // Import the posts already on the account (or published while it was disconnected) right away.
                accountsRepository.setNextImport(account.id, now)
                // Real-time comments when the platform can push them; the polling stays either way.
                try {
                    adapter.subscribeToCommentNotifications(account, it.tokens)
                } catch (e: PlatformException) {
                    // Best effort: never fails the connection.
                }
            }
        }
    }

}
