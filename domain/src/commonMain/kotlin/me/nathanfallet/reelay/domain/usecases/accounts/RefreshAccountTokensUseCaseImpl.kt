package me.nathanfallet.reelay.domain.usecases.accounts

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.alerts.AlertPayload
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.AlertsRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

class RefreshAccountTokensUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val alertsRepository: AlertsRepository,
    private val platformAdapters: PlatformAdapters,
    private val clock: Clock = Clock.System,
) : RefreshAccountTokensUseCase {

    override suspend fun invoke(accountId: Long) {
        val account = accountsRepository.get(accountId) ?: return
        if (account.status != AccountStatus.CONNECTED) return
        val tokens = accountsRepository.getTokens(accountId) ?: return
        val adapter = platformAdapters.get(account.platform)
        try {
            val refreshed = adapter.refreshTokens(account, tokens)
            accountsRepository.updateTokens(accountId, refreshed, adapter.nextTokenRefresh(refreshed, clock.now()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.AuthExpired) {
            val now = clock.now()
            accountsRepository.updateStatus(accountId, AccountStatus.NEEDS_REAUTH, e.message)
            accountsRepository.setNextTokenRefresh(accountId, null)
            if (!alertsRepository.exists(accountId, null, AlertKind.AUTH_EXPIRED, now - 24.hours)) {
                alertsRepository.create(
                    AlertPayload(accountId, null, AlertKind.AUTH_EXPIRED, "@${account.username} must be reconnected: ${e.message}"),
                    now,
                )
            }
        } catch (e: Exception) {
            accountsRepository.setNextTokenRefresh(accountId, clock.now() + 1.hours)
        }
    }

}
