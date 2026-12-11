package me.nathanfallet.reelay.domain.usecases.alerts

/**
 * Looks for the signs of a silently throttled account after a new reading of [publicationId]:
 *
 * - **Low views early**: fewer than the configured views two hours after going live.
 * - **Below the median**: the account's latest publications (the streak length) all sit under its
 *   median divided by the configured divisor. Publications are compared at the same age, the age of
 *   the youngest of the streak, so a fresh post is never compared to a month-old one.
 *
 * Each alert is raised once (per publication, or per streak).
 */
interface DetectThrottlingUseCase {

    suspend operator fun invoke(publicationId: Long)

}
