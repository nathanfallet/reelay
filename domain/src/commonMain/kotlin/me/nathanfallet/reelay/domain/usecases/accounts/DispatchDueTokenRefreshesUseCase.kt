package me.nathanfallet.reelay.domain.usecases.accounts

/** The scheduler's token step: queues a refresh for every account whose tokens are due. Returns how many. */
interface DispatchDueTokenRefreshesUseCase {

    suspend operator fun invoke(): Int

}
