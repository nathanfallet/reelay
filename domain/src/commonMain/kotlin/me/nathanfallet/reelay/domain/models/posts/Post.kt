package me.nathanfallet.reelay.domain.models.posts

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import kotlin.time.Instant

/**
 * A publication we want: one piece of content (a video, or several media for a carousel), its caption,
 * and the options, aimed at one or more accounts. What actually happens on each account is a
 * [Publication].
 *
 * [mediaIds] are in display order: one video is a reel / short, several media make a carousel.
 * [title] is used where the platform has one (YouTube); [caption] + [hashtags] everywhere else.
 */
@Serializable
data class Post(
    val id: Long,
    val title: String?,
    val caption: String,
    val hashtags: List<String>,
    val mediaIds: List<Long>,
    val coverMediaId: Long?,
    val thumbOffsetMs: Long?,
    val options: PostOptions,
    val scheduledAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {

    /** The caption as published: the text, then the hashtags (each with a single leading #). */
    val fullCaption: String
        get() {
            val tags = hashtags.joinToString(" ") { "#" + it.trimStart('#') }
            return listOf(caption.trim(), tags).filter { it.isNotEmpty() }.joinToString("\n\n")
        }

}

/** Per-post publishing flags. Each one is only sent to the platforms that support it. */
@Serializable
data class PostOptions(
    /** The "AI-generated" / synthetic media disclosure. */
    val aiGenerated: Boolean = false,
    /** Instagram trial reel: shown to non-followers first. Null = a regular reel. */
    val trialReel: TrialReelStrategy? = null,
    /** Instagram: also show the reel in the profile grid / feed. */
    val shareToFeed: Boolean = true,
)

/** How an Instagram trial reel graduates to the followers (the API's `graduation_strategy`). */
@Serializable
enum class TrialReelStrategy {
    /** Stays a trial until a human shares it from the app. */
    MANUAL,

    /** Graduates automatically if it performs well with non-followers. */
    SS_PERFORMANCE,
}

/** What it takes to create or replace a post's content. */
data class PostPayload(
    val title: String? = null,
    val caption: String,
    val hashtags: List<String> = emptyList(),
    val mediaIds: List<Long>,
    val coverMediaId: Long? = null,
    val thumbOffsetMs: Long? = null,
    val options: PostOptions = PostOptions(),
    val scheduledAt: Instant? = null,
)

/** The post [this] payload would make, to check it before anything is stored. */
fun PostPayload.preview(at: Instant): Post = Post(
    id = 0,
    title = title,
    caption = caption,
    hashtags = hashtags,
    mediaIds = mediaIds,
    coverMediaId = coverMediaId,
    thumbOffsetMs = thumbOffsetMs,
    options = options,
    scheduledAt = scheduledAt,
    createdAt = at,
    updatedAt = at,
)

/** A post's overall state, derived from its publications. */
@Serializable
enum class PostStatus {
    /** Not aimed at any account yet. */
    DRAFT,
    SCHEDULED, PUBLISHING, AWAITING_CREATOR, PUBLISHED, PARTIALLY_PUBLISHED, FAILED, CANCELLED;

    companion object {
        fun of(publications: List<Publication>): PostStatus {
            val states = publications.map { it.state }
            val live = setOf(PublicationState.PUBLISHED, PublicationState.AWAITING_CREATOR)
            return when {
                states.isEmpty() -> DRAFT
                states.all { it == PublicationState.CANCELLED } -> CANCELLED
                states.all { it == PublicationState.PUBLISHED || it == PublicationState.CANCELLED } -> PUBLISHED
                states.all { it in live || it == PublicationState.CANCELLED } -> AWAITING_CREATOR
                states.any { it == PublicationState.QUEUED || it == PublicationState.PUBLISHING } -> PUBLISHING
                states.any { it == PublicationState.SCHEDULED } -> SCHEDULED
                states.any { it in live } -> PARTIALLY_PUBLISHED
                else -> FAILED
            }
        }
    }
}

/** A post with its publications, the unit every surface shows. */
@Serializable
data class PostDetail(
    val post: Post,
    val publications: List<Publication>,
) {
    val status: PostStatus get() = PostStatus.of(publications)
}
