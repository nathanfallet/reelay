package me.nathanfallet.reelay.presentation.routes

import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.alerts.Alert
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.comments.*
import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostDetail
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import kotlin.time.Instant

/** Domain values shared by the route tests. */
object Fixtures {
    val now: Instant = Instant.parse("2026-03-01T12:00:00Z")

    val account = Account(
        id = 1, platform = Platform.INSTAGRAM, remoteId = "17841400000000000", username = "creator",
        displayName = "A creator", profilePictureUrl = null, status = AccountStatus.CONNECTED, statusMessage = null,
        maxPostsPerDay = null, minGapMinutes = null, tokenExpiresAt = null, nextTokenRefreshAt = null,
        createdAt = now, updatedAt = now,
    )

    val post = Post(
        id = 10, title = null, caption = "Three tips", hashtags = listOf("tips"), mediaIds = listOf(5),
        coverMediaId = null, thumbOffsetMs = null, options = PostOptions(), scheduledAt = null,
        createdAt = now, updatedAt = now,
    )

    val publication = Publication(
        id = 20, postId = 10, accountId = 1, platform = Platform.INSTAGRAM, method = PublicationMethod.API_DIRECT,
        state = PublicationState.PUBLISHED, scheduledAt = now, remoteId = "1789", remoteUrl = "https://www.instagram.com/reel/abc/",
        publishedAt = now, error = null, attempts = 1, nextAttemptAt = null, progress = null, snapshotCount = 1,
        nextSnapshotAt = null, nextCommentsPollAt = null, createdAt = now, updatedAt = now,
    )

    val detail = PostDetail(post, listOf(publication))

    val snapshot = MetricSnapshot(
        id = 30, publicationId = 20, capturedAt = now, ageMinutes = 60, checkpoint = "H1",
        values = MetricValues(views = 120, reach = 100, likes = 9, comments = 2, shares = null),
    )

    val comment = Comment(
        id = 40, publicationId = 20, accountId = 1, remoteId = "c1", parentRemoteId = null, authorRemoteId = "u1",
        authorUsername = "fan", text = "GUIDE please", postedAt = now, likeCount = null,
        replyState = CommentReplyState.UNANSWERED, fetchedAt = now, updatedAt = now,
    )

    val alert = Alert(
        id = 50, accountId = 1, publicationId = 20, kind = AlertKind.LOW_VIEWS_EARLY,
        message = "Only 4 views at H+2.", createdAt = now, acknowledgedAt = null,
    )

    val trigger = CommentTrigger(
        id = 60, postId = 10, keyword = "GUIDE", dmMessage = "Here it is", publicReply = "Sent you a DM!",
        active = true, createdAt = now,
    )
}
