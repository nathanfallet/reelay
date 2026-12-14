package me.nathanfallet.reelay.domain.usecases.publications

/** Queues the import of every connected account whose import is due. Returns how many were queued. */
interface DispatchDueImportsUseCase {

    suspend operator fun invoke(): Int

}

/** Queues an account's import now (the "Import now" action). False for an unknown account. */
interface QueueImportUseCase {

    suspend operator fun invoke(accountId: Long): Boolean

}
