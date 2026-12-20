package me.nathanfallet.reelay.domain.usecases.watch

import me.nathanfallet.reelay.domain.models.watch.OutlierReport
import me.nathanfallet.reelay.domain.models.watch.WatchedAccountDetail
import me.nathanfallet.reelay.domain.models.watch.WatchedAccountSummary
import me.nathanfallet.reelay.domain.models.watch.WatchedVideoTimeline

/**
 * Follows a public professional account: reads it right away (so a refusal, a personal account for
 * instance, is said at once and nothing is kept), then once a day. Following it again only changes its
 * niche. Throws [me.nathanfallet.reelay.domain.models.platforms.PlatformException] when it cannot be read.
 */
interface FollowAccountUseCase {
    suspend operator fun invoke(username: String, niche: String? = null): WatchedAccountDetail
}

interface UnfollowAccountUseCase {
    suspend operator fun invoke(watchedAccountId: Long): Boolean
}

/** Every followed account at a glance. */
interface ListWatchedAccountsUseCase {
    suspend operator fun invoke(): List<WatchedAccountSummary>
}

/** A followed account with its followers over the last [days] days and its posts. */
interface GetWatchedAccountUseCase {
    suspend operator fun invoke(watchedAccountId: Long, days: Int = 90): WatchedAccountDetail?
}

/** Reads a followed account now. Null when it does not exist; the error, when the read failed, is kept on it. */
interface ReadWatchedAccountUseCase {
    suspend operator fun invoke(watchedAccountId: Long): WatchedAccountDetail?
}

/** Queues the reading of the followed accounts that are due. */
interface DispatchDueWatchReadsUseCase {
    suspend operator fun invoke(): Int
}

/**
 * The posts of the last [days] days at [minMultiple]× their account's median and more, and those
 * under half of it, with what the winners and the flops have in common. Optionally one niche or account.
 */
interface FindOutliersUseCase {
    suspend operator fun invoke(
        minMultiple: Double = 3.0,
        days: Int = 30,
        niche: String? = null,
        watchedAccountId: Long? = null,
        limit: Int = 50,
    ): OutlierReport
}

/** A watched post from its link (or shortcode, or id), with all its readings. Null when not followed. */
interface GetWatchedVideoUseCase {
    suspend operator fun invoke(reference: String): WatchedVideoTimeline?
}
