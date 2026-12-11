package me.nathanfallet.reelay.domain.services.platforms

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.repositories.AccountsRepository

/** What a platform call on behalf of an account needs. */
data class PlatformSession(val account: Account, val tokens: AccountTokens, val adapter: PlatformAdapter)

/**
 * Opens a [PlatformSession] for an account, after checking it is connected and its platform declares
 * the capability about to be used. Failures come out as [PlatformException]s, like the calls themselves.
 */
class PlatformSessions(
    private val accountsRepository: AccountsRepository,
    private val platformAdapters: PlatformAdapters,
) {

    suspend fun open(accountId: Long, capability: Capability): PlatformSession {
        val account = accountsRepository.get(accountId) ?: throw PlatformException.Rejected("The account no longer exists.")
        val adapter = platformAdapters.require(account.platform, capability)
        if (account.status != AccountStatus.CONNECTED) {
            throw PlatformException.AuthExpired("@${account.username} is not connected (${account.statusMessage ?: account.status.name}).")
        }
        val tokens = accountsRepository.getTokens(account.id)
            ?: throw PlatformException.AuthExpired("@${account.username} has no tokens.")
        return PlatformSession(account, tokens, adapter)
    }

}
