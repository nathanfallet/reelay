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
            publicationsRepository.setNextCommentsPoll(it.id, now + 15.minutes)
            jobQueue.enqueueComments(it.id)
        }
        return due.size
    }

}
