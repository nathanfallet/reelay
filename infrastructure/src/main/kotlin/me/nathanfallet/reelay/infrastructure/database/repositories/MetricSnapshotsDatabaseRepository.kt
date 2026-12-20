package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.repositories.MetricSnapshotsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.MetricSnapshots
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.time.Instant

class MetricSnapshotsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : MetricSnapshotsRepository {

    override suspend fun create(
        publicationId: Long,
        capturedAt: Instant,
        ageMinutes: Long?,
        checkpoint: String?,
        values: MetricValues,
    ): MetricSnapshot =
        transactionManager.suspendTransaction {
            val id = MetricSnapshots.insertAndGetId {
                it[MetricSnapshots.publicationId] = publicationId
                it[MetricSnapshots.capturedAt] = capturedAt
                it[MetricSnapshots.ageMinutes] = ageMinutes
                it[MetricSnapshots.checkpoint] = checkpoint
                it[views] = values.views
                it[engagedViews] = values.engagedViews
                it[reach] = values.reach
                it[likes] = values.likes
                it[comments] = values.comments
                it[shares] = values.shares
                it[saves] = values.saves
                it[reposts] = values.reposts
                it[followsGained] = values.followsGained
                it[profileVisits] = values.profileVisits
                it[linkClicks] = values.linkClicks
                it[totalWatchTimeSeconds] = values.totalWatchTimeSeconds
                it[averageWatchTimeSeconds] = values.averageWatchTimeSeconds
                it[completionRate] = values.completionRate
                it[skipRate] = values.skipRate
                it[trafficSources] = values.trafficSources?.let { sources -> Serialization.json.encodeToString(sources) }
                it[raw] = values.raw
            }.value
            MetricSnapshot(id, publicationId, capturedAt, ageMinutes, checkpoint, values)
        }

    override suspend fun listByPublication(publicationId: Long): List<MetricSnapshot> =
        transactionManager.suspendTransaction {
            MetricSnapshots.selectAll()
                .where { MetricSnapshots.publicationId eq publicationId }
                .orderBy(MetricSnapshots.capturedAt to SortOrder.ASC)
                .map { MetricSnapshots.toMetricSnapshot(it) }
        }

    override suspend fun listByPublications(publicationIds: Collection<Long>): Map<Long, List<MetricSnapshot>> {
        if (publicationIds.isEmpty()) return emptyMap()
        return transactionManager.suspendTransaction {
            publicationIds.chunked(500).flatMap { chunk ->
                MetricSnapshots.selectAll()
                    .where { MetricSnapshots.publicationId inList chunk }
                    .orderBy(MetricSnapshots.capturedAt to SortOrder.ASC)
                    .map { MetricSnapshots.toMetricSnapshot(it) }
            }.groupBy { it.publicationId }
        }
    }

    override suspend fun latestByPublications(publicationIds: Collection<Long>): Map<Long, MetricSnapshot> {
        if (publicationIds.isEmpty()) return emptyMap()
        return transactionManager.suspendTransaction {
            // Small per publication (a dozen readings over months): fetch, then keep the newest of each.
            MetricSnapshots.selectAll()
                .where { MetricSnapshots.publicationId inList publicationIds }
                .map { MetricSnapshots.toMetricSnapshot(it) }
                .groupBy { it.publicationId }
                .mapValues { (_, snapshots) -> snapshots.maxBy { it.capturedAt } }
        }
    }

}
