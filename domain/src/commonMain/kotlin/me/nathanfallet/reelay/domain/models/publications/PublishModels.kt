package me.nathanfallet.reelay.domain.models.publications

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.posts.Post
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * Everything an adapter needs to publish a post on one account. [media] is in display order, each
 * with a signed public URL for the platforms that pull media (Instagram); the bytes are read through
 * the media storage for those that take uploads. [progress] is the resume point of a previous attempt.
 */
data class PublishRequest(
    val post: Post,
    val publication: Publication,
    val media: List<PublishMedia>,
    val cover: PublishMedia?,
    val progress: String?,
)

data class PublishMedia(
    val asset: MediaAsset,
    val publicUrl: String?,
)

/** What a publish attempt achieved. */
sealed class PublishOutcome {

    /** Live: the platform's id, a link to it, and when it went live. */
    data class Published(val remoteId: String, val remoteUrl: String?, val publishedAt: Instant) : PublishOutcome()

    /** Started, still processing on the platform: call again after [retryAfter] with [progress]. */
    data class InProgress(val progress: String, val retryAfter: Duration) : PublishOutcome()

    /**
     * Delivered to the creator's inbox (draft): a human finishes it in the app. When [checkAfter] is
     * set, the adapter is called again then (with [progress]) to find the video once it is posted, and
     * answers [Published] when the platform's API gives it.
     */
    data class AwaitingCreator(val progress: String, val message: String, val checkAfter: Duration? = null) : PublishOutcome()

}
