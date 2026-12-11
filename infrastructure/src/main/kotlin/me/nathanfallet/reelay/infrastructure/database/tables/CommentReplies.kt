package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.comments.CommentReply
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.ReplyKind
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object CommentReplies : LongIdTable() {

    val commentId = reference("comment_id", Comments, onDelete = ReferenceOption.CASCADE)
    val publicationId = reference("publication_id", Publications, onDelete = ReferenceOption.CASCADE)
    val kind = enumerationByName("kind", 20, ReplyKind::class)
    val text = text("text")
    val triggerId = reference("trigger_id", CommentTriggers, onDelete = ReferenceOption.SET_NULL).nullable()
    val status = enumerationByName("status", 10, DeliveryStatus::class)
    val remoteId = varchar("remote_id", 255).nullable()
    val error = text("error").nullable()
    val createdAt = timestamp("created_at")

    init {
        index(false, commentId)
        index(false, createdAt)
    }

    fun toCommentReply(row: ResultRow) = CommentReply(
        id = row[id].value,
        commentId = row[commentId].value,
        publicationId = row[publicationId].value,
        kind = row[kind],
        text = row[text],
        triggerId = row[triggerId]?.value,
        status = row[status],
        remoteId = row[remoteId],
        error = row[error],
        createdAt = row[createdAt],
    )

}
