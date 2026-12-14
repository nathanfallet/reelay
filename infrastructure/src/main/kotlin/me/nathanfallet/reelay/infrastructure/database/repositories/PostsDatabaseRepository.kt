package me.nathanfallet.reelay.infrastructure.database.repositories

import me.nathanfallet.reelay.api.Serialization
import me.nathanfallet.reelay.domain.models.posts.Post
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.infrastructure.database.TransactionManager
import me.nathanfallet.reelay.infrastructure.database.tables.PostMedia
import me.nathanfallet.reelay.infrastructure.database.tables.Posts
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*
import kotlin.time.Clock
import kotlin.time.Instant

class PostsDatabaseRepository(
    private val transactionManager: TransactionManager,
) : PostsRepository {

    override suspend fun list(limit: Long, offset: Long): List<Post> =
        transactionManager.suspendTransaction {
            val rows = Posts.selectAll()
                .orderBy(Posts.createdAt to SortOrder.DESC, Posts.id to SortOrder.DESC)
                .limit(limit.toInt()).offset(offset)
                .toList()
            withMedia(rows)
        }

    override suspend fun get(id: Long): Post? =
        transactionManager.suspendTransaction {
            withMedia(Posts.selectAll().where { Posts.id eq id }.toList()).firstOrNull()
        }

    override suspend fun getAll(ids: Collection<Long>): List<Post> {
        if (ids.isEmpty()) return emptyList()
        return transactionManager.suspendTransaction {
            withMedia(Posts.selectAll().where { Posts.id inList ids }.toList())
        }
    }

    override suspend fun create(payload: PostPayload, createdAt: Instant?): Post =
        transactionManager.suspendTransaction {
            val now = Clock.System.now()
            val id = Posts.insertAndGetId {
                write(it, payload)
                it[Posts.createdAt] = createdAt ?: now
                it[updatedAt] = now
            }.value
            writeMedia(id, payload.mediaIds)
            withMedia(Posts.selectAll().where { Posts.id eq id }.toList()).single()
        }

    override suspend fun update(id: Long, payload: PostPayload): Post? =
        transactionManager.suspendTransaction {
            val updated = Posts.update({ Posts.id eq id }) {
                write(it, payload)
                it[updatedAt] = Clock.System.now()
            }
            if (updated == 0) return@suspendTransaction null
            PostMedia.deleteWhere { PostMedia.postId eq id }
            writeMedia(id, payload.mediaIds)
            withMedia(Posts.selectAll().where { Posts.id eq id }.toList()).single()
        }

    override suspend fun delete(id: Long): Boolean =
        transactionManager.suspendTransaction {
            Posts.deleteWhere { Posts.id eq id } == 1
        }

    override suspend fun isMediaUsed(mediaId: Long): Boolean =
        transactionManager.suspendTransaction {
            !PostMedia.selectAll().where { PostMedia.mediaId eq mediaId }.empty() ||
                    !Posts.selectAll().where { Posts.coverMediaId eq mediaId }.empty()
        }

    private fun write(statement: org.jetbrains.exposed.v1.core.statements.UpdateBuilder<*>, payload: PostPayload) {
        statement[Posts.title] = payload.title
        statement[Posts.caption] = payload.caption
        statement[Posts.hashtags] = Serialization.json.encodeToString(payload.hashtags)
        statement[Posts.coverMediaId] = payload.coverMediaId
        statement[Posts.thumbOffsetMs] = payload.thumbOffsetMs
        statement[Posts.postOptions] = Serialization.json.encodeToString(payload.options)
        statement[Posts.scheduledAt] = payload.scheduledAt
    }

    private fun writeMedia(postId: Long, mediaIds: List<Long>) {
        mediaIds.forEachIndexed { index, mediaId ->
            PostMedia.insert {
                it[PostMedia.postId] = postId
                it[PostMedia.mediaId] = mediaId
                it[position] = index
            }
        }
    }

    /** Maps [rows] to posts, loading every post's media in one query. */
    private fun withMedia(rows: List<ResultRow>): List<Post> {
        if (rows.isEmpty()) return emptyList()
        val ids = rows.map { it[Posts.id].value }
        val media = PostMedia.selectAll()
            .where { PostMedia.postId inList ids }
            .orderBy(PostMedia.position to SortOrder.ASC)
            .groupBy({ it[PostMedia.postId].value }, { it[PostMedia.mediaId].value })
        return rows.map { Posts.toPost(it, media[it[Posts.id].value].orEmpty()) }
    }

}
