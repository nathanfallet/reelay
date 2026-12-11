package me.nathanfallet.reelay.domain.usecases.publications

import me.nathanfallet.reelay.domain.models.accounts.CadenceRule
import me.nathanfallet.reelay.domain.models.publications.CadenceVerdict
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.CadenceGuard
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class CheckCadenceUseCaseImpl(
    private val accountsRepository: AccountsRepository,
    private val publicationsRepository: PublicationsRepository,
    private val runtimeSettings: RuntimeSettings,
) : CheckCadenceUseCase {

    override suspend fun invoke(accountId: Long, at: Instant, ignorePublicationIds: Set<Long>): CadenceVerdict {
        val account = accountsRepository.get(accountId) ?: throw IllegalArgumentException("Unknown account: $accountId.")
        val rule = CadenceRule(
            maxPostsPerDay = account.maxPostsPerDay ?: runtimeSettings.int(Setting.CADENCE_MAX_POSTS_PER_DAY),
            minGapMinutes = account.minGapMinutes ?: runtimeSettings.int(Setting.CADENCE_MIN_GAP_MINUTES),
        )
        // Wide enough to find the next free slot after a fully booked fortnight.
        val existing = publicationsRepository
            .listForAccountBetween(accountId, at - CadenceGuard.WINDOW, at + 14.days, COUNTED)
            .filter { it.id !in ignorePublicationIds }
            .map { it.publishedAt ?: it.scheduledAt }
        val evaluation = CadenceGuard.evaluate(rule, existing, at)
        return CadenceVerdict(
            accountId = account.id,
            username = account.username,
            at = at,
            rule = rule,
            allowed = evaluation.allowed,
            reasons = evaluation.reasons,
            nextAllowedAt = evaluation.nextAllowedAt,
        )
    }

    companion object {
        /** Everything that is or will be live counts; failed and cancelled publications do not. */
        val COUNTED = setOf(
            PublicationState.SCHEDULED,
            PublicationState.QUEUED,
            PublicationState.PUBLISHING,
            PublicationState.AWAITING_CREATOR,
            PublicationState.PUBLISHED,
        )
    }

}
