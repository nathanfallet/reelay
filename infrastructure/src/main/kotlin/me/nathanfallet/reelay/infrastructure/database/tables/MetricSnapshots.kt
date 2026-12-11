package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

/** Append-only metric history: one row per reading, nulls where the platform gave nothing. */
object MetricSnapshots : LongIdTable() {

    val publicationId = reference("publication_id", Publications, onDelete = ReferenceOption.CASCADE)
    val capturedAt = timestamp("captured_at")
    val ageMinutes = long("age_minutes").nullable()
    val checkpoint = varchar("checkpoint", 10).nullable()
    val views = long("views").nullable()
    val engagedViews = long("engaged_views").nullable()
    val reach = long("reach").nullable()
    val likes = long("likes").nullable()
    val comments = long("comments").nullable()
    val shares = long("shares").nullable()
    val saves = long("saves").nullable()
    val reposts = long("reposts").nullable()
    val followsGained = long("follows_gained").nullable()
    val profileVisits = long("profile_visits").nullable()
    val linkClicks = long("link_clicks").nullable()
    val totalWatchTimeSeconds = double("total_watch_time_seconds").nullable()
    val averageWatchTimeSeconds = double("average_watch_time_seconds").nullable()
    val completionRate = double("completion_rate").nullable()
    val skipRate = double("skip_rate").nullable()

    /** JSON object source → share, null when the platform gives no breakdown. */
    val trafficSources = text("traffic_sources").nullable()
    val raw = text("raw").nullable()

    init {
        index(false, publicationId, capturedAt)
    }

    fun toMetricSnapshot(row: ResultRow) = MetricSnapshot(
        id = row[id].value,
        publicationId = row[publicationId].value,
        capturedAt = row[capturedAt],
        ageMinutes = row[ageMinutes],
        checkpoint = row[checkpoint],
        values = MetricValues(
            views = row[views],
            engagedViews = row[engagedViews],
            reach = row[reach],
            likes = row[likes],
            comments = row[comments],
            shares = row[shares],
            saves = row[saves],
            reposts = row[reposts],
            followsGained = row[followsGained],
            profileVisits = row[profileVisits],
            linkClicks = row[linkClicks],
            totalWatchTimeSeconds = row[totalWatchTimeSeconds],
            averageWatchTimeSeconds = row[averageWatchTimeSeconds],
            completionRate = row[completionRate],
            skipRate = row[skipRate],
            trafficSources = row[trafficSources]?.let { Serialization.json.decodeFromString(it) },
            raw = row[raw],
        ),
    )

}
