package me.nathanfallet.reelay.domain.usecases.metrics

import me.nathanfallet.reelay.domain.models.metrics.MethodSummary
import me.nathanfallet.reelay.domain.models.metrics.PublicationStats
import me.nathanfallet.reelay.domain.models.metrics.StatsComparison
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.MetricSnapshotsRepository
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.ThrottleDetector
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** Joins publications with their post, account and latest reading. */
class PublicationStatsAssembler(
    private val postsRepository: PostsRepository,
    private val accountsRepository: AccountsRepository,
    private val metricSnapshotsRepository: MetricSnapshotsRepository,
) {
    suspend fun assemble(publications: List<Publication>): List<PublicationStats> {
        val posts = postsRepository.getAll(publications.map { it.postId }.distinct()).associateBy { it.id }
        val accounts = accountsRepository.list().associateBy { it.id }
        val latest = metricSnapshotsRepository.latestByPublications(publications.map { it.id })
        return publications.map { PublicationStats(it, posts[it.postId], accounts[it.accountId], latest[it.id]) }
    }
}

class ListPublicationStatsUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val assembler: PublicationStatsAssembler,
) : ListPublicationStatsUseCase {
    override suspend fun invoke(states: Set<PublicationState>, accountId: Long?, platform: Platform?, limit: Int): List<PublicationStats> {
        val publications = if (states == setOf(PublicationState.PUBLISHED)) {
            publicationsRepository.listPublished(accountId, platform, limit, 0)
        } else {
            publicationsRepository.listByStates(states, accountId, limit).filter { platform == null || it.platform == platform }
        }
        return assembler.assemble(publications)
    }
}

class TopPublicationsUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val assembler: PublicationStatsAssembler,
    private val clock: Clock = Clock.System,
) : TopPublicationsUseCase {
    override suspend fun invoke(accountId: Long?, platform: Platform?, days: Int, limit: Int): List<PublicationStats> {
        val since = clock.now() - days.days
        val recent = publicationsRepository.listPublished(accountId, platform, 500, 0)
            .filter { (it.publishedAt ?: it.scheduledAt) >= since }
        return assembler.assemble(recent)
            .sortedWith(compareByDescending<PublicationStats> { it.latest?.values?.views ?: -1L }.thenByDescending { it.latest?.values?.reach ?: -1L })
            .take(limit)
    }
}

class ComparePublicationsUseCaseImpl(
    private val publicationsRepository: PublicationsRepository,
    private val metricSnapshotsRepository: MetricSnapshotsRepository,
    private val assembler: PublicationStatsAssembler,
) : ComparePublicationsUseCase {
    override suspend fun invoke(
        publicationIds: List<Long>?,
        accountId: Long?,
        platform: Platform?,
        ageHours: Int,
        limit: Int,
    ): StatsComparison {
        val publications = publicationIds?.mapNotNull { publicationsRepository.get(it) }
            ?.filter { it.state == PublicationState.PUBLISHED }
            ?: publicationsRepository.listPublished(accountId, platform, limit, 0)
        val ageMinutes = ageHours * 60L
        val rows = assembler.assemble(publications).mapNotNull { stats ->
            val history = metricSnapshotsRepository.listByPublication(stats.publication.id)
            // Only publications that reached the age: a younger one would be compared unfairly.
            if (history.none { (it.ageMinutes ?: 0) >= ageMinutes }) return@mapNotNull null
            stats.copy(atAge = history.lastOrNull { (it.ageMinutes ?: Long.MAX_VALUE) <= ageMinutes } ?: history.first())
        }
        val byMethod = rows.groupBy { it.publication.method }.map { (method, group) ->
            MethodSummary(
                method = method,
                publications = group.size,
                medianViews = group.mapNotNull { it.atAge?.values?.views }.takeIf { it.isNotEmpty() }?.let { ThrottleDetector.median(it) },
                medianReach = group.mapNotNull { it.atAge?.values?.reach }.takeIf { it.isNotEmpty() }?.let { ThrottleDetector.median(it) },
            )
        }
        return StatsComparison(ageHours, rows, byMethod)
    }
}
