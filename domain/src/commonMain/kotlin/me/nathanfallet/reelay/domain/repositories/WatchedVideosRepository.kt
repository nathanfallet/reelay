package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.watch.DiscoveredMedia
import me.nathanfallet.reelay.domain.models.watch.WatchedVideo
import me.nathanfallet.reelay.domain.models.watch.WatchedVideoReading
import kotlin.time.Instant

/** The posts of the watched accounts, and their dated readings. */
interface WatchedVideosRepository {

    /** The post as stored, created the first time it is seen (its caption and link kept up to date). */
    suspend fun upsert(watchedAccountId: Long, media: DiscoveredMedia, shortcode: String?, now: Instant): WatchedVideo

    suspend fun addReading(videoId: Long, capturedAt: Instant, views: Long?, likes: Long?, comments: Long?): WatchedVideoReading

    /** The posts of these accounts. */
    suspend fun listByAccounts(watchedAccountIds: Collection<Long>): List<WatchedVideo>

    /** The readings of each post, oldest first; posts without readings are absent. */
    suspend fun listReadings(videoIds: Collection<Long>): Map<Long, List<WatchedVideoReading>>

    suspend fun get(id: Long): WatchedVideo?

    suspend fun findByShortcode(shortcode: String): WatchedVideo?

    suspend fun findByRemoteId(remoteId: String): WatchedVideo?

}
