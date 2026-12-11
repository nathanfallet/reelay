package me.nathanfallet.reelay.domain.usecases.accounts

/**
 * The token refresh job: renews an account's tokens before they expire. When the platform says the
 * account must be reconnected, the account is marked so and an alert is raised; a temporary failure
 * is tried again an hour later.
 */
interface RefreshAccountTokensUseCase {

    suspend operator fun invoke(accountId: Long)

}
