package me.nathanfallet.reelay.infrastructure.database.tables

import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.datetime.timestamp

object Posts : LongIdTable() {

    val title = text("title").nullable()
    val caption = text("caption")

    /** JSON array of strings. */
    val hashtags = text("hashtags")
    val coverMediaId = reference("cover_media_id", MediaAssets, onDelete = ReferenceOption.SET_NULL).nullable()
    val thumbOffsetMs = long("thumb_offset_ms").nullable()

    /** JSON of [PostOptions]. */
    val postOptions = text("post_options")
    val scheduledAt = timestamp("scheduled_at").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = timestamp("updated_at")

    fun toPost(row: ResultRow, mediaIds: List<Long>) = Post(
        id = row[id].value,
        title = row[title],
        caption = row[caption],
        hashtags = Serialization.json.decodeFromString(row[hashtags]),
        mediaIds = mediaIds,
        coverMediaId = row[coverMediaId]?.value,
        thumbOffsetMs = row[thumbOffsetMs],
        options = Serialization.json.decodeFromString<PostOptions>(row[postOptions]),
        scheduledAt = row[scheduledAt],
        createdAt = row[createdAt],
        updatedAt = row[updatedAt],
    )

}

/** The media of a post, in display order. Restricts deleting an asset a post still uses. */
object PostMedia : Table() {

    val postId = reference("post_id", Posts, onDelete = ReferenceOption.CASCADE)
    val mediaId = reference("media_id", MediaAssets, onDelete = ReferenceOption.RESTRICT)
    val position = integer("sort_order")

    override val primaryKey = PrimaryKey(postId, position)

}
