package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.metrics.RetentionPoint
import me.nathanfallet.reelay.domain.models.metrics.RetentionSource
import me.nathanfallet.reelay.domain.repositories.RetentionCurvesRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.RetentionCurves
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.time.Instant

class RetentionCurvesDatabaseRepository(
    private val transactionManager: TransactionManager,
) : RetentionCurvesRepository {

    override suspend fun create(
        publicationId: Long,
        source: RetentionSource,
        durationSeconds: Double,
        points: List<RetentionPoint>,
        rawPoints: List<RetentionPoint>,
        note: String?,
        capturedAt: Instant,
    ): RetentionCurve =
        transactionManager.suspendTransaction {
            val id = RetentionCurves.insertAndGetId {
                it[RetentionCurves.publicationId] = publicationId
                it[curveSource] = source
                it[RetentionCurves.durationSeconds] = durationSeconds
                it[RetentionCurves.points] = Serialization.json.encodeToString(points)
                it[RetentionCurves.rawPoints] = Serialization.json.encodeToString(rawPoints)
                it[RetentionCurves.note] = note
                it[RetentionCurves.capturedAt] = capturedAt
            }.value
            RetentionCurve(id, publicationId, source, durationSeconds, points, rawPoints, note, capturedAt)
        }

    override suspend fun listByPublication(publicationId: Long): List<RetentionCurve> =
        transactionManager.suspendTransaction {
            RetentionCurves.selectAll()
                .where { RetentionCurves.publicationId eq publicationId }
                .orderBy(RetentionCurves.capturedAt to SortOrder.DESC)
                .map { RetentionCurves.toRetentionCurve(it) }
        }

}
