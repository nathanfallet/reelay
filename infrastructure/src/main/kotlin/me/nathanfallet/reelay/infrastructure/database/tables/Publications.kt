package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object Publications : LongIdTable() {

    val postId = reference("post_id", Posts, onDelete = ReferenceOption.CASCADE)
    val accountId = reference("account_id", Accounts, onDelete = ReferenceOption.CASCADE)
    val platform = enumerationByName("platform", 20, Platform::class)
    val method = enumerationByName("publish_method", 20, PublicationMethod::class)
    val state = enumerationByName("publication_state", 20, PublicationState::class)
    val scheduledAt = timestamp("scheduled_at")
    val remoteId = varchar("remote_id", 255).nullable()
    val remoteUrl = text("remote_url").nullable()
    val publishedAt = timestamp("published_at").nullable()
    val error = text("error").nullable()
    val attempts = integer("attempts")
    val nextAttemptAt = timestamp("next_attempt_at").nullable()
    val progress = text("progress").nullable()
    val snapshotCount = integer("snapshot_count")
    val nextSnapshotAt = timestamp("next_snapshot_at").nullable()
    val nextCommentsPollAt = timestamp("next_comments_poll_at").nullable()
    val commentsPolledAt = timestamp("comments_polled_at").nullable()
    val commentsError = text("comments_error").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")

    init {
        index(false, state, scheduledAt)
        index(false, accountId, scheduledAt)
        index(false, nextSnapshotAt)
        index(false, nextCommentsPollAt)
        index(false, platform, remoteId)
    }

    fun toPublication(row: ResultRow) = Publication(
        id = row[id].value,
        postId = row[postId].value,
        accountId = row[accountId].value,
        platform = row[platform],
        method = row[method],
        state = row[state],
        scheduledAt = row[scheduledAt],
        remoteId = row[remoteId],
        remoteUrl = row[remoteUrl],
        publishedAt = row[publishedAt],
        error = row[error],
        attempts = row[attempts],
        nextAttemptAt = row[nextAttemptAt],
        progress = row[progress],
        snapshotCount = row[snapshotCount],
        nextSnapshotAt = row[nextSnapshotAt],
        nextCommentsPollAt = row[nextCommentsPollAt],
        createdAt = row[createdAt],
        updatedAt = row[updatedAt],
        commentsPolledAt = row[commentsPolledAt],
        commentsError = row[commentsError],
    )

}
