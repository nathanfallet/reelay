package me.nathanfallet.reelay.domain.usecases.accounts

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.platforms.PlatformInfo
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters

class ListAccountsUseCaseImpl(
    private val accountsRepository: AccountsRepository,
) : ListAccountsUseCase {
    override suspend fun invoke() = accountsRepository.list()
}

class GetAccountUseCaseImpl(
    private val accountsRepository: AccountsRepository,
) : GetAccountUseCase {
    override suspend fun invoke(id: Long) = accountsRepository.get(id)
}

class UpdateAccountCadenceUseCaseImpl(
    private val accountsRepository: AccountsRepository,
) : UpdateAccountCadenceUseCase {
    override suspend fun invoke(id: Long, maxPostsPerDay: Int?, minGapMinutes: Int?): Account? {
        require(maxPostsPerDay == null || maxPostsPerDay >= 1) { "Max posts per day must be at least 1." }
        require(minGapMinutes == null || minGapMinutes >= 0) { "The minimum gap cannot be negative." }
        return accountsRepository.updateCadence(id, maxPostsPerDay, minGapMinutes)
    }
}

class DeleteAccountUseCaseImpl(
    private val accountsRepository: AccountsRepository,
) : DeleteAccountUseCase {
    override suspend fun invoke(id: Long) = accountsRepository.delete(id)
}

class ListPlatformsUseCaseImpl(
    private val platformAdapters: PlatformAdapters,
) : ListPlatformsUseCase {
    override suspend fun invoke() = platformAdapters.all.map {
        PlatformInfo(it.platform, it.isConfigured(), it.publicationMethod, it.capabilities)
    }
}
