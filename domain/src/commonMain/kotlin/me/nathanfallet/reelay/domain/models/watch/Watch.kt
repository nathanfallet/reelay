package me.nathanfallet.reelay.domain.models.watch

import me.nathanfallet.reelay.domain.models.platforms.Platform
import kotlin.time.Instant

/**
 * Someone else's public professional account, followed to study what works for it: read once a day
 * through the platform's API (Instagram Business Discovery), never with a login of theirs.
 */
data class WatchedAccount(
    val id: Long,
    val platform: Platform,
    val username: String,
    /** A free label to group accounts (the niche, the format studied...). */
    val niche: String?,
    /** The display name the platform gave at the last reading. */
    val name: String?,
    val createdAt: Instant,
    val lastReadAt: Instant?,
    val nextReadAt: Instant?,
    /** Why the last reading failed, null once one succeeds. */
    val lastError: String?,
)

/** One reading of a watched account: followers and posts count, nulls where the platform gave nothing. */
data class WatchedAccountReading(
    val id: Long,
    val watchedAccountId: Long,
    val capturedAt: Instant,
    val followers: Long?,
    val mediaCount: Long?,
)

/** A post of a watched account, as first seen. */
data class WatchedVideo(
    val id: Long,
    val watchedAccountId: Long,
    val remoteId: String,
    /** The code in the post's link (instagram.com/reel/{shortcode}), to find it back from a link. */
    val shortcode: String?,
    val permalink: String?,
    val mediaType: String?,
    val caption: String,
    val publishedAt: Instant,
    val firstSeenAt: Instant,
)

/** One reading of a watched post. Null where the account hides it (likes) or the post has none (photos). */
data class WatchedVideoReading(
    val id: Long,
    val videoId: Long,
    val capturedAt: Instant,
    val views: Long?,
    val likes: Long?,
    val comments: Long?,
)

/** What a platform returns about an account it lets anyone look up. */
data class DiscoveredAccount(
    val username: String,
    val name: String?,
    val followers: Long?,
    val mediaCount: Long?,
    /** Its latest posts, newest first. */
    val media: List<DiscoveredMedia>,
)

data class DiscoveredMedia(
    val remoteId: String,
    val permalink: String?,
    val mediaType: String?,
    val caption: String,
    val publishedAt: Instant,
    val views: Long?,
    val likes: Long?,
    val comments: Long?,
)
