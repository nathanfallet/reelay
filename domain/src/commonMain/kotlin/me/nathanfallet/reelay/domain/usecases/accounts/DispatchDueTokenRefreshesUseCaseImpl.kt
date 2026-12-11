package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.services.JobQueue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

class DispatchDueTokenRefreshesUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val jobQueue: JobQueue,
    private val clock: Clock = Clock.System,
) : DispatchDueTokenRefreshesUseCase {

    override suspend fun invoke(): Int {
        val now = clock.now()
        val due = accountsRepository.listDueForTokenRefresh(now)
        due.forEach {
            // A lease: the job sets the real next time; if it is lost, this one brings it back.
            accountsRepository.setNextTokenRefresh(it.id, now + 1.hours)
            jobQueue.enqueueTokenRefresh(it.id)
        }
        return due.size
    }

}
