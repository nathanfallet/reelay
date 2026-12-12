package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.metrics.PublicationStats
import me.nathanfallet.reelay.domain.models.metrics.StatsComparison
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.publications.PublicationState

/**
 * Publications with their post, account and latest reading: in [states] (live ones by default),
 * optionally for one account or platform. Live ones newest first, upcoming ones soonest first.
 */
interface ListPublicationStatsUseCase {
    suspend operator fun invoke(
        states: Set<PublicationState> = setOf(PublicationState.PUBLISHED),
        accountId: Long? = null,
        platform: Platform? = null,
        limit: Int = 50,
    ): List<PublicationStats>
}

/** The best live publications of the last [days] days, by views (then reach). */
interface TopPublicationsUseCase {
    suspend operator fun invoke(accountId: Long? = null, platform: Platform? = null, days: Int = 30, limit: Int = 10): List<PublicationStats>
}

/**
 * Compares live publications at the same age ([ageHours] after going live): the given ones, or the
 * latest of an account / platform. Includes a summary per publication method (API, inbox draft,
 * manual), to see whether a method changes the reach. Publications not yet that old are left out.
 */
interface ComparePublicationsUseCase {
    suspend operator fun invoke(
        publicationIds: List<Long>? = null,
        accountId: Long? = null,
        platform: Platform? = null,
        ageHours: Int = 24,
        limit: Int = 30,
    ): StatsComparison
}
