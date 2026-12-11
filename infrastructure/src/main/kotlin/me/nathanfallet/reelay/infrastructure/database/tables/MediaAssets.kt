package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object MediaAssets : LongIdTable() {

    val kind = enumerationByName("kind", 10, MediaKind::class)
    val fileName = varchar("file_name", 255)
    val contentType = varchar("content_type", 100)
    val sizeBytes = long("size_bytes")
    val sha256 = varchar("sha256", 64).uniqueIndex()
    val durationSeconds = double("duration_seconds").nullable()
    val width = integer("width").nullable()
    val height = integer("height").nullable()
    val storageKey = varchar("storage_key", 255)
    val createdAt = timestamp("created_at")

    fun toMediaAsset(row: ResultRow) = MediaAsset(
        id = row[id].value,
        kind = row[kind],
        fileName = row[fileName],
        contentType = row[contentType],
        sizeBytes = row[sizeBytes],
        sha256 = row[sha256],
        durationSeconds = row[durationSeconds],
        width = row[width],
        height = row[height],
        storageKey = row[storageKey],
        createdAt = row[createdAt],
    )

}
