package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.metrics.RetentionSource
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object RetentionCurves : LongIdTable() {

    val publicationId = reference("publication_id", Publications, onDelete = ReferenceOption.CASCADE)
    val curveSource = enumerationByName("curve_source", 10, RetentionSource::class)
    val durationSeconds = double("duration_seconds")

    /** JSON arrays of points: normalized (100 points) and as received. */
    val points = text("points")
    val rawPoints = text("raw_points")
    val note = text("note").nullable()
    val capturedAt = timestamp("captured_at")

    init {
        index(false, publicationId, capturedAt)
    }

    fun toRetentionCurve(row: ResultRow) = RetentionCurve(
        id = row[id].value,
        publicationId = row[publicationId].value,
        source = row[curveSource],
        durationSeconds = row[durationSeconds],
        points = Serialization.json.decodeFromString(row[points]),
        rawPoints = Serialization.json.decodeFromString(row[rawPoints]),
        note = row[note],
        capturedAt = row[capturedAt],
    )

}
