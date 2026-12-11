package me.nathanfallet.reelay.domain.usecases.metrics

/** The scheduler's metrics step: queues every snapshot that is due. Returns how many. */
interface DispatchDueSnapshotsUseCase {

    suspend operator fun invoke(): Int

}
