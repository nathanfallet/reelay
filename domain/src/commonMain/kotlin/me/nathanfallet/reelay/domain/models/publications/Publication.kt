package me.nathanfallet.reelay.domain.models.publications

import kotlinx.serialization.Serializable
import me.nathanfallet.reelay.domain.models.platforms.Platform
import kotlin.time.Instant

/**
 * The result of a [me.nathanfallet.reelay.domain.models.posts.Post] on ONE account: when it is due,
 * how it is published ([method]), where it stands, and what the platform calls it once live.
 *
 * [progress] is the adapter's own resume point (an Instagram container id, a TikTok publish id…),
 * so a publish that waits for the platform's processing resumes instead of starting over.
 * [nextSnapshotAt] / [nextCommentsPollAt] drive the background metric snapshots and comment polling;
 * [commentsPolledAt] is the last successful read of the comments, [commentsError] why the latest one
 * failed (null once one succeeds).
 */
@Serializable
data class Publication(
    val id: Long,
    val postId: Long,
    val accountId: Long,
    val platform: Platform,
    val method: PublicationMethod,
    val state: PublicationState,
    val scheduledAt: Instant,
    val remoteId: String?,
    val remoteUrl: String?,
    val publishedAt: Instant?,
    val error: String?,
    val attempts: Int,
    val nextAttemptAt: Instant?,
    val progress: String?,
    val snapshotCount: Int,
    val nextSnapshotAt: Instant?,
    val nextCommentsPollAt: Instant?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val commentsPolledAt: Instant? = null,
    val commentsError: String? = null,
)

/** How a publication reaches the platform: kept to compare reach by method. */
@Serializable
enum class PublicationMethod {
    /** Published by the platform's API, end to end. */
    API_DIRECT,

    /** Uploaded to the creator's inbox (TikTok); a human taps "post" in the app. */
    INBOX_DRAFT,

    /** Posted by hand from the app, then registered in reelay to be measured. */
    MANUAL,

    /** Found live on the account by the import (posted before reelay, by hand, or with another tool). */
    IMPORTED,
}

/** Where a publication stands. */
@Serializable
enum class PublicationState {
    /** Waiting for its time. */
    SCHEDULED,

    /** Due, handed to the worker. */
    QUEUED,

    /** Started on the platform, waiting for its processing (resumed from [Publication.progress]). */
    PUBLISHING,

    /** Delivered to the creator's inbox: waiting for a human to post it from the app. */
    AWAITING_CREATOR,

    /** Live on the platform. */
    PUBLISHED,

    /** Gave up: see [Publication.error]. */
    FAILED,

    /** Cancelled before going live. */
    CANCELLED,
}
