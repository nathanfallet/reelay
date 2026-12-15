package me.nathanfallet.reelay.domain.usecases.comments

import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.JobQueue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

class DispatchDueCommentPollsUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val jobQueue: JobQueue,
    private val clock: Clock = Clock.System,
) : DispatchDueCommentPollsUseCase {

    override suspend fun invoke(): Int {
        val now = clock.now()
        val due = publicationsRepository.listDueForComments(now, 100)
        due.forEach {
            // A short lease: the job sets the real next read; a job lost on the way is retried soon.
            publicationsRepository.setNextCommentsPoll(it.id, now + 5.minutes)
            jobQueue.enqueueComments(it.id)
        }
        return due.size
    }

}
