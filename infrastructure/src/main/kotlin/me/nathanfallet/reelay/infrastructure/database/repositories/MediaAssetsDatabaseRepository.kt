package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaAssetPayload
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.MediaAssets
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import kotlin.time.Clock

class MediaAssetsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : MediaAssetsRepository {

    override suspend fun list(limit: Long, offset: Long): List<MediaAsset> =
        transactionManager.suspendTransaction {
            MediaAssets.selectAll()
                .orderBy(MediaAssets.createdAt to SortOrder.DESC)
                .limit(limit.toInt()).offset(offset)
                .map { MediaAssets.toMediaAsset(it) }
        }

    override suspend fun get(id: Long): MediaAsset? =
        transactionManager.suspendTransaction {
            MediaAssets.selectAll().where { MediaAssets.id eq id }.map { MediaAssets.toMediaAsset(it) }.firstOrNull()
        }

    override suspend fun getAll(ids: Collection<Long>): List<MediaAsset> {
        if (ids.isEmpty()) return emptyList()
        return transactionManager.suspendTransaction {
            MediaAssets.selectAll().where { MediaAssets.id inList ids }.map { MediaAssets.toMediaAsset(it) }
        }
    }

    override suspend fun getBySha256(sha256: String): MediaAsset? =
        transactionManager.suspendTransaction {
            MediaAssets.selectAll().where { MediaAssets.sha256 eq sha256 }.map { MediaAssets.toMediaAsset(it) }.firstOrNull()
        }

    override suspend fun create(payload: MediaAssetPayload): MediaAsset =
        transactionManager.suspendTransaction {
            val now = Clock.System.now()
            val id = MediaAssets.insertAndGetId {
                it[kind] = payload.kind
                it[fileName] = payload.fileName
                it[contentType] = payload.contentType
                it[sizeBytes] = payload.sizeBytes
                it[sha256] = payload.sha256
                it[durationSeconds] = payload.durationSeconds
                it[width] = payload.width
                it[height] = payload.height
                it[storageKey] = payload.storageKey
                it[createdAt] = now
            }.value
            MediaAsset(
                id, payload.kind, payload.fileName, payload.contentType, payload.sizeBytes, payload.sha256,
                payload.durationSeconds, payload.width, payload.height, payload.storageKey, now,
            )
        }

    override suspend fun delete(id: Long): Boolean =
        transactionManager.suspendTransaction {
            MediaAssets.deleteWhere { MediaAssets.id eq id } == 1
        }

}
