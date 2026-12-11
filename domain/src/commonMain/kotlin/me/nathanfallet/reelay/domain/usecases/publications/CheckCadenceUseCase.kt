package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.models.publications.CadenceVerdict
import kotlin.time.Instant

/**
 * Whether one more publication on an account at a given time fits its cadence rule (the account's own,
 * else the defaults of the settings), and when the next slot is if it does not.
 */
interface CheckCadenceUseCase {

    suspend operator fun invoke(accountId: Long, at: Instant, ignorePublicationIds: Set<Long> = emptySet()): CadenceVerdict

}
