package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.accounts.OAuthState
import kotlin.time.Instant

/** The pending OAuth flows. */
interface OAuthStatesRepository {

    suspend fun create(state: OAuthState)

    /** Reads and deletes the state (single use). Null when unknown or already used. */
    suspend fun consume(state: String): OAuthState?

    /** Drops the flows started before [before]. */
    suspend fun deleteOlderThan(before: Instant)

}
