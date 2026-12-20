package me.nathanfallet.reelay.domain.usecases.accounts

import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.repositories.AccountSnapshotsRepository
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.services.JobQueue
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import me.nathanfallet.reelay.domain.services.platforms.PlatformSessions
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

class DispatchDueAccountSnapshotsUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val platformAdapters: PlatformAdapters,
    private val jobQueue: JobQueue,
    private val clock: Clock = Clock.System,
) : DispatchDueAccountSnapshotsUseCase {

    override suspend fun invoke(): Int {
        val now = clock.now()
        val due = accountsRepository.listDueForStats(now)
            .filter { platformAdapters.supports(it.platform, Capability.ACCOUNT_STATS) }
        due.forEach {
            // A lease: the job sets the real next time; if it is lost, this one brings it back.
            accountsRepository.setNextStats(it.id, now + 1.hours)
            jobQueue.enqueueAccountSnapshot(it.id)
        }
        return due.size
    }

}

class CaptureAccountSnapshotUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val accountSnapshotsRepository: AccountSnapshotsRepository,
    private val platformSessions: PlatformSessions,
    private val clock: Clock = Clock.System,
) : CaptureAccountSnapshotUseCase {

    override suspend fun invoke(accountId: Long): AccountSnapshot? {
        accountsRepository.get(accountId) ?: return null
        val now = clock.now()
        return try {
            val session = platformSessions.open(accountId, Capability.ACCOUNT_STATS)
            val stats = session.adapter.fetchAccountStats(session.account, session.tokens)
            accountSnapshotsRepository.create(accountId, now, stats).also {
                accountsRepository.setNextStats(accountId, now + INTERVAL)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PlatformException.RateLimited) {
            accountsRepository.setNextStats(accountId, now + e.retryAfter)
            null
        } catch (e: PlatformException.AuthExpired) {
            accountsRepository.updateStatus(accountId, AccountStatus.NEEDS_REAUTH, e.message)
            accountsRepository.setNextStats(accountId, now + INTERVAL)
            null
        } catch (e: PlatformException) {
            accountsRepository.setNextStats(accountId, now + 1.hours)
            null
        }
    }

    companion object {
        /** Several readings a day, so the followers gained per day hold at the day's bounds. */
        val INTERVAL = 6.hours
    }

}

class ListAccountSnapshotsUseCaseImpl(
    private val accountSnapshotsRepository: AccountSnapshotsRepository,
    private val clock: Clock = Clock.System,
) : ListAccountSnapshotsUseCase {

    override suspend fun invoke(accountId: Long, days: Int): List<AccountSnapshot> =
        accountSnapshotsRepository.listByAccount(accountId, clock.now() - days.coerceIn(1, 3650).days)

}
