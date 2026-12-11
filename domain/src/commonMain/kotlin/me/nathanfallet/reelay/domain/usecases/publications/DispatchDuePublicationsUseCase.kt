package me.nathanfallet.reelay.domain.usecases.publications

/** The scheduler's publishing step: queues every publication that is due. Returns how many. */
interface DispatchDuePublicationsUseCase {

    suspend operator fun invoke(): Int

}
