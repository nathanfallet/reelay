package me.nathanfallet.reelay.domain.services

import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Hands due publications to the worker. A publication is leased while its job is in the queue: if the
 * job is lost (a crash, a dead-lettered message), the lease runs out and the scheduler queues it again.
 * The publish use case re-checks the state, so a publication queued twice is still published once.
 */
class PublicationDispatcher(
    private val publicationsRepository: PublicationsRepository,
    private val jobQueue: JobQueue,
    private val clock: Clock = Clock.System,
    private val lease: Duration = 15.minutes,
) {

    /** Queues [publication] if it is due. False when someone else changed it first. */
    suspend fun dispatch(publication: Publication): Boolean {
        val now = clock.now()
        when (publication.state) {
            PublicationState.SCHEDULED ->
                if (!publicationsRepository.transition(publication.id, setOf(PublicationState.SCHEDULED), PublicationState.QUEUED, now)) {
                    return false
                }

            PublicationState.QUEUED, PublicationState.PUBLISHING, PublicationState.AWAITING_CREATOR -> Unit
            else -> return false
        }
        publicationsRepository.setNextAttempt(publication.id, now + lease)
        jobQueue.enqueuePublish(publication.id)
        return true
    }

    /** Queues every publication due now. Returns how many were queued. */
    suspend fun dispatchDue(limit: Int = 50): Int =
        publicationsRepository.listDueForPublishing(clock.now(), limit).count { dispatch(it) }

}
