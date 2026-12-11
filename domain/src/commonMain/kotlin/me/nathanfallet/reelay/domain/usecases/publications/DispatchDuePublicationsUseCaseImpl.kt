package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.services.PublicationDispatcher

class DispatchDuePublicationsUseCaseImpl(
    private val publicationDispatcher: PublicationDispatcher,
) : DispatchDuePublicationsUseCase {

    override suspend fun invoke(): Int = publicationDispatcher.dispatchDue()

}
