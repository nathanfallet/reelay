package me.nathanfallet.reelay.domain.usecases.watch

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.watch.DiscoveredAccount
import me.nathanfallet.reelay.domain.models.watch.WatchedAccountDetail
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.WatchedAccountsRepository
import me.nathanfallet.reelay.domain.repositories.WatchedVideosRepository
import me.nathanfallet.reelay.domain.services.JobQueue
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Reads the followed accounts through one of the connected accounts (Instagram Business Discovery
 * reads other accounts on behalf of one of yours): right away when one is followed, then once a day.
 */
class AccountWatchReader(
    private val watchedAccountsRepository: WatchedAccountsRepository,
    private val watchedVideosRepository: WatchedVideosRepository,
    private val accountsRepository: AccountsRepository,
    private val platformAdapters: PlatformAdapters,
    private val platformSessions: PlatformSessions,
    private val jobQueue: JobQueue,
    private val getWatchedAccount: GetWatchedAccountUseCase,
    private val clock: Clock = Clock.System,
) : FollowAccountUseCase, ReadWatchedAccountUseCase, DispatchDueWatchReadsUseCase {

    override suspend fun invoke(username: String, niche: String?): WatchedAccountDetail {
        val name = WatchLinks.username(username)
            ?: throw IllegalArgumentException("\"$username\" is not an Instagram username.")
        val label = niche?.trim()?.ifBlank { null }
        watchedAccountsRepository.getByUsername(Platform.INSTAGRAM, name)?.let { existing ->
            if (label != null && label != existing.niche) watchedAccountsRepository.setNiche(existing.id, label)
            return getWatchedAccount(existing.id)!!
        }
        val now = clock.now()
        val discovered = discover(name)
        val account = watchedAccountsRepository.create(Platform.INSTAGRAM, name, label, now)
        store(account.id, discovered, now)
        return getWatchedAccount(account.id)!!
    }

    override suspend fun invoke(watchedAccountId: Long): WatchedAccountDetail? {
        val account = watchedAccountsRepository.get(watchedAccountId) ?: return null
        val now = clock.now()
        try {
            store(account.id, discover(account.username), now)
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.RateLimited) {
            watchedAccountsRepository.recordRead(account.id, now, null, e.message, now + e.retryAfter)
        } catch (e: PlatformException) {
            watchedAccountsRepository.recordRead(account.id, now, null, e.message, now + RETRY)
        }
        return getWatchedAccount(account.id)
    }

    override suspend fun invoke(): Int {
        val now = clock.now()
        val due = watchedAccountsRepository.listDue(now, MAX_PER_ROUND)
        due.forEach {
            // A lease: the job sets the real next time; if it is lost, this one brings it back.
            watchedAccountsRepository.setNextRead(it.id, now + 1.hours)
            jobQueue.enqueueWatchRead(it.id)
        }
        return due.size
    }

    private suspend fun store(id: Long, discovered: DiscoveredAccount, now: Instant) {
        watchedAccountsRepository.addReading(id, now, discovered.followers, discovered.mediaCount)
        discovered.media.forEach { media ->
            val video = watchedVideosRepository.upsert(id, media, media.permalink?.let(WatchLinks::shortcode), now)
            watchedVideosRepository.addReading(video.id, now, media.views, media.likes, media.comments)
        }
        watchedAccountsRepository.recordRead(id, now, discovered.name, null, now + INTERVAL)
    }

    /**
     * Reads [username] through each connected Instagram account in turn, until one is allowed to: a
     * refusal on one (another login setup, a missing permission) does not mean all refuse.
     */
    private suspend fun discover(username: String): DiscoveredAccount {
        val readers = accountsRepository.list().filter {
            it.status == AccountStatus.CONNECTED && platformAdapters.supports(it.platform, Capability.ACCOUNT_DISCOVERY)
        }
        if (readers.isEmpty()) throw PlatformException.Rejected(NO_READER)
        var refusal: PlatformException? = null
        for (reader in readers) {
            try {
                val session = platformSessions.open(reader.id, Capability.ACCOUNT_DISCOVERY)
                return session.adapter.discoverAccount(session.account, session.tokens, username)
            } catch (e: PlatformException.Rejected) {
                refusal = e
            } catch (e: PlatformException.AuthExpired) {
                refusal = e
            }
        }
        throw refusal!!
    }

    companion object {
        /** One reading a day: enough to compare posts at equal age, and gentle on the platform's limits. */
        val INTERVAL = 24.hours
        val RETRY = 6.hours
        const val MAX_PER_ROUND = 50
        const val NO_READER = "No connected account can read other accounts: connect an Instagram professional " +
                "account first (Business Discovery reads other accounts on behalf of one of yours)."
    }

}

/** Unfollowing: the account goes, with its readings and posts. */
class UnfollowAccountUseCaseImpl(
    private val watchedAccountsRepository: WatchedAccountsRepository,
) : UnfollowAccountUseCase {

    override suspend fun invoke(watchedAccountId: Long): Boolean = watchedAccountsRepository.delete(watchedAccountId)

}
