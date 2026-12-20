package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.watch.WatchedVideo
import me.nathanfallet.reelay.domain.models.watch.WatchedVideoReading
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

/** The posts of the watched accounts. */
object WatchedVideos : LongIdTable() {

    val watchedAccountId = reference("watched_account_id", WatchedAccounts, onDelete = ReferenceOption.CASCADE)
    val remoteId = varchar("remote_id", 255)
    val shortcode = varchar("shortcode", 64).nullable()
    val permalink = text("permalink").nullable()
    val mediaType = varchar("media_type", 30).nullable()
    val caption = text("caption")
    val publishedAt = timestamp("published_at")
    val firstSeenAt = timestamp("first_seen_at")

    init {
        uniqueIndex(watchedAccountId, remoteId)
        index(false, shortcode)
    }

    fun toWatchedVideo(row: ResultRow) = WatchedVideo(
        id = row[id].value,
        watchedAccountId = row[watchedAccountId].value,
        remoteId = row[remoteId],
        shortcode = row[shortcode],
        permalink = row[permalink],
        mediaType = row[mediaType],
        caption = row[caption],
        publishedAt = row[publishedAt],
        firstSeenAt = row[firstSeenAt],
    )

}

/** Append-only readings of the watched posts. */
object WatchedVideoReadings : LongIdTable() {

    val videoId = reference("video_id", WatchedVideos, onDelete = ReferenceOption.CASCADE)
    val capturedAt = timestamp("captured_at")
    val views = long("views_count").nullable()
    val likes = long("likes_count").nullable()
    val comments = long("comments_count").nullable()

    init {
        index(false, videoId, capturedAt)
    }

    fun toReading(row: ResultRow) = WatchedVideoReading(
        id = row[id].value,
        videoId = row[videoId].value,
        capturedAt = row[capturedAt],
        views = row[views],
        likes = row[likes],
        comments = row[comments],
    )

}
