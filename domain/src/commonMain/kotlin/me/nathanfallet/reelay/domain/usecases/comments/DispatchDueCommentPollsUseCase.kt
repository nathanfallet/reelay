package me.nathanfallet.reelay.domain.usecases.comments

/** The scheduler's comments step: queues every comment poll that is due. Returns how many. */
interface DispatchDueCommentPollsUseCase {

    suspend operator fun invoke(): Int

}
