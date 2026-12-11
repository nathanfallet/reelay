package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.comments.Comment
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object Comments : LongIdTable() {

    val publicationId = reference("publication_id", Publications, onDelete = ReferenceOption.CASCADE)
    val accountId = reference("account_id", Accounts, onDelete = ReferenceOption.CASCADE)
    val remoteId = varchar("remote_id", 255)
    val parentRemoteId = varchar("parent_remote_id", 255).nullable()
    val authorRemoteId = varchar("author_remote_id", 255).nullable()
    val authorUsername = varchar("author_username", 255).nullable()
    val text = text("text")
    val postedAt = timestamp("posted_at")
    val likeCount = long("like_count").nullable()
    val replyState = enumerationByName("reply_state", 20, CommentReplyState::class)
    val fetchedAt = timestamp("fetched_at")
    val updatedAt = timestamp("updated_at")

    init {
        uniqueIndex(publicationId, remoteId)
        index(false, replyState, postedAt)
    }

    fun toComment(row: ResultRow) = Comment(
        id = row[id].value,
        publicationId = row[publicationId].value,
        accountId = row[accountId].value,
        remoteId = row[remoteId],
        parentRemoteId = row[parentRemoteId],
        authorRemoteId = row[authorRemoteId],
        authorUsername = row[authorUsername],
        text = row[text],
        postedAt = row[postedAt],
        likeCount = row[likeCount],
        replyState = row[replyState],
        fetchedAt = row[fetchedAt],
        updatedAt = row[updatedAt],
    )

}
