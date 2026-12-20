package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.domain.models.watch.DiscoveredMedia
import me.nathanfallet.reelay.domain.models.watch.WatchedVideo
import me.nathanfallet.reelay.domain.models.watch.WatchedVideoReading
import me.nathanfallet.reelay.domain.repositories.WatchedVideosRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.WatchedVideoReadings
import me.nathanfallet.reelay.infrastructure.database.tables.WatchedVideos
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.time.Instant

class WatchedVideosDatabaseRepository(
    private val transactionManager: TransactionManager,
) : WatchedVideosRepository {

    override suspend fun upsert(watchedAccountId: Long, media: DiscoveredMedia, shortcode: String?, now: Instant): WatchedVideo =
        transactionManager.suspendTransaction {
            val where = (WatchedVideos.watchedAccountId eq watchedAccountId) and (WatchedVideos.remoteId eq media.remoteId)
            val existing = WatchedVideos.selectAll().where { where }.firstOrNull()?.let(WatchedVideos::toWatchedVideo)
            if (existing == null) {
                val id = WatchedVideos.insertAndGetId {
                    it[WatchedVideos.watchedAccountId] = watchedAccountId
                    it[remoteId] = media.remoteId
                    it[WatchedVideos.shortcode] = shortcode
                    it[permalink] = media.permalink
                    it[mediaType] = media.mediaType
                    it[caption] = media.caption
                    it[publishedAt] = media.publishedAt
                    it[firstSeenAt] = now
                }.value
                WatchedVideo(id, watchedAccountId, media.remoteId, shortcode, media.permalink, media.mediaType, media.caption, media.publishedAt, now)
            } else {
                val updated = existing.copy(
                    caption = media.caption,
                    permalink = media.permalink ?: existing.permalink,
                    shortcode = shortcode ?: existing.shortcode,
                )
                if (updated != existing) {
                    WatchedVideos.update({ WatchedVideos.id eq existing.id }) {
                        it[caption] = updated.caption
                        it[permalink] = updated.permalink
                        it[WatchedVideos.shortcode] = updated.shortcode
                    }
                }
                updated
            }
        }

    override suspend fun addReading(videoId: Long, capturedAt: Instant, views: Long?, likes: Long?, comments: Long?): WatchedVideoReading =
        transactionManager.suspendTransaction {
            val id = WatchedVideoReadings.insertAndGetId {
                it[WatchedVideoReadings.videoId] = videoId
                it[WatchedVideoReadings.capturedAt] = capturedAt
                it[WatchedVideoReadings.views] = views
                it[WatchedVideoReadings.likes] = likes
                it[WatchedVideoReadings.comments] = comments
            }.value
            WatchedVideoReading(id, videoId, capturedAt, views, likes, comments)
        }

    override suspend fun listByAccounts(watchedAccountIds: Collection<Long>): List<WatchedVideo> =
        if (watchedAccountIds.isEmpty()) emptyList() else transactionManager.suspendTransaction {
            WatchedVideos.selectAll().where { WatchedVideos.watchedAccountId inList watchedAccountIds }.map(WatchedVideos::toWatchedVideo)
        }

    override suspend fun listReadings(videoIds: Collection<Long>): Map<Long, List<WatchedVideoReading>> =
        if (videoIds.isEmpty()) emptyMap() else transactionManager.suspendTransaction {
            videoIds.chunked(500).flatMap { chunk ->
                WatchedVideoReadings.selectAll()
                    .where { WatchedVideoReadings.videoId inList chunk }
                    .orderBy(WatchedVideoReadings.capturedAt to SortOrder.ASC)
                    .map(WatchedVideoReadings::toReading)
            }.groupBy { it.videoId }
        }

    override suspend fun get(id: Long): WatchedVideo? = transactionManager.suspendTransaction {
        WatchedVideos.selectAll().where { WatchedVideos.id eq id }.firstOrNull()?.let(WatchedVideos::toWatchedVideo)
    }

    override suspend fun findByShortcode(shortcode: String): WatchedVideo? = transactionManager.suspendTransaction {
        WatchedVideos.selectAll().where { WatchedVideos.shortcode eq shortcode }.firstOrNull()?.let(WatchedVideos::toWatchedVideo)
    }

    override suspend fun findByRemoteId(remoteId: String): WatchedVideo? = transactionManager.suspendTransaction {
        WatchedVideos.selectAll().where { WatchedVideos.remoteId eq remoteId }.firstOrNull()?.let(WatchedVideos::toWatchedVideo)
    }

}
