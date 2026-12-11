package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.platforms.Platform

/**
 * Finishes connecting an account, from the platform's callback: checks the anti-forgery [state] (single
 * use, recent, same platform), exchanges the [code] for tokens, and stores the account. Connecting an
 * account again updates it (new tokens, CONNECTED) instead of creating a duplicate.
 */
interface CompleteAccountConnectionUseCase {

    suspend operator fun invoke(platform: Platform, state: String, code: String): Account

}

/** The callback does not match a connection started here (expired, replayed or forged). */
class InvalidOAuthStateException : IllegalArgumentException(
    "This connection link is invalid or has expired. Start again from the Accounts page."
)
