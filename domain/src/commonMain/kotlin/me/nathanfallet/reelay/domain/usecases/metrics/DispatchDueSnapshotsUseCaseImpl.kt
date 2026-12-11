package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.JobQueue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

class DispatchDueSnapshotsUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val jobQueue: JobQueue,
    private val clock: Clock = Clock.System,
) : DispatchDueSnapshotsUseCase {

    override suspend fun invoke(): Int {
        val now = clock.now()
        val due = publicationsRepository.listDueForSnapshot(now, 100)
        due.forEach {
            // A lease: the job sets the real next time; a lost job comes back after it.
            publicationsRepository.setNextSnapshot(it.id, now + 15.minutes)
            jobQueue.enqueueSnapshot(it.id)
        }
        return due.size
    }

}
