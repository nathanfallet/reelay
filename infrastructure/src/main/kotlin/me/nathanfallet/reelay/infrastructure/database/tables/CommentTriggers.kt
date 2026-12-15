package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.domain.models.comments.CommentTrigger
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.comments.TriggerDelivery
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object CommentTriggers : LongIdTable() {

    val postId = reference("post_id", Posts, onDelete = ReferenceOption.CASCADE)
    val keyword = varchar("keyword", 255)
    val dmMessage = text("dm_message")
    val publicReply = text("public_reply").nullable()
    val active = bool("active")
    val createdAt = timestamp("created_at")

    fun toCommentTrigger(row: ResultRow) = CommentTrigger(
        id = row[id].value,
        postId = row[postId].value,
        keyword = row[keyword],
        dmMessage = row[dmMessage],
        publicReply = row[publicReply],
        active = row[active],
        createdAt = row[createdAt],
    )

}

/** One row per (post, person) a trigger fired for: the uniqueness guard and the DM journal. */
object TriggerDeliveries : LongIdTable() {

    val triggerId = reference("trigger_id", CommentTriggers, onDelete = ReferenceOption.CASCADE)
    val postId = reference("post_id", Posts, onDelete = ReferenceOption.CASCADE)
    val publicationId = reference("publication_id", Publications, onDelete = ReferenceOption.CASCADE)
    val commentId = reference("comment_id", Comments, onDelete = ReferenceOption.CASCADE)
    val recipientKey = varchar("recipient_key", 255)
    val recipientUsername = varchar("recipient_username", 255).nullable()
    val dmStatus = enumerationByName("dm_status", 10, DeliveryStatus::class)
    val dmError = text("dm_error").nullable()
    val publicReplyStatus = enumerationByName("public_reply_status", 10, DeliveryStatus::class).nullable()
    val publicReplyError = text("public_reply_error").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")
    val dmMessageId = varchar("dm_message_id", 255).nullable()
    val dmRecipientId = varchar("dm_recipient_id", 255).nullable()
    val dmSeenAt = timestamp("dm_seen_at").nullable()

    init {
        uniqueIndex(postId, recipientKey)
        index(false, createdAt)
        index(false, dmMessageId)
        index(false, dmRecipientId)
    }

    fun toTriggerDelivery(row: ResultRow) = TriggerDelivery(
        id = row[id].value,
        triggerId = row[triggerId].value,
        postId = row[postId].value,
        publicationId = row[publicationId].value,
        commentId = row[commentId].value,
        recipientKey = row[recipientKey],
        recipientUsername = row[recipientUsername],
        dmStatus = row[dmStatus],
        dmError = row[dmError],
        publicReplyStatus = row[publicReplyStatus],
        publicReplyError = row[publicReplyError],
        createdAt = row[createdAt],
        updatedAt = row[updatedAt],
        dmMessageId = row[dmMessageId],
        dmRecipientId = row[dmRecipientId],
        dmSeenAt = row[dmSeenAt],
    )

}
