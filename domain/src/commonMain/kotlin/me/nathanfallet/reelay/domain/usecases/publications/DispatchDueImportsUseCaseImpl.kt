package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.services.JobQueue
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

class DispatchDueImportsUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val platformAdapters: PlatformAdapters,
    private val jobQueue: JobQueue,
    private val clock: Clock = Clock.System,
) : DispatchDueImportsUseCase {

    override suspend fun invoke(): Int {
        val now = clock.now()
        val due = accountsRepository.listDueForImport(now)
            .filter { platformAdapters.supports(it.platform, Capability.IMPORT) }
        due.forEach {
            // A lease: the job sets the real next time; if it is lost, this one brings it back.
            accountsRepository.setNextImport(it.id, now + 1.hours)
            jobQueue.enqueueImport(it.id)
        }
        return due.size
    }

}

class QueueImportUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val jobQueue: JobQueue,
    private val clock: Clock = Clock.System,
) : QueueImportUseCase {

    override suspend fun invoke(accountId: Long): Boolean {
        accountsRepository.get(accountId) ?: return false
        accountsRepository.setNextImport(accountId, clock.now() + 1.hours)
        jobQueue.enqueueImport(accountId)
        return true
    }

}
