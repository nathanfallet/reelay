package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.metrics.AccountOverview
import me.nathanfallet.reelay.domain.models.metrics.PostPerformance
import me.nathanfallet.reelay.domain.models.metrics.ViewsCurve
import kotlin.time.Instant

/** Every connected account at a glance, with its last [days] UTC days (today included, so far). */
interface GetAccountsOverviewUseCase {
    suspend operator fun invoke(days: Int = 14): List<AccountOverview>
}

/**
 * Live publications with their latest reading, views at H+2, H+24 and D+3 against their account's
 * median at the same age, and their trigger DMs; newest first. Filters: one account, published
 * between [since] and [until], trial reels only.
 */
interface ListPostPerformanceUseCase {
    suspend operator fun invoke(
        accountId: Long? = null,
        since: Instant? = null,
        until: Instant? = null,
        trialOnly: Boolean = false,
        limit: Int = 200,
    ): List<PostPerformance>
}

/** A publication's views over its age against its account's median curve. Null when unknown. */
interface GetViewsCurveUseCase {
    suspend operator fun invoke(publicationId: Long): ViewsCurve?
}
