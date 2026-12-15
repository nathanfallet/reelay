package me.nathanfallet.reelay.client.api.comments

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import me.nathanfallet.reelay.api.requests.comments.IgnoreCommentRequest
import me.nathanfallet.reelay.api.requests.comments.ReplyToCommentRequest
import me.nathanfallet.reelay.api.resources.comments.CommentsApi
import me.nathanfallet.reelay.api.responses.comments.CommentReplyResponse
import me.nathanfallet.reelay.api.responses.comments.CommentResponse
import me.nathanfallet.reelay.api.responses.comments.CommentsPollResponse
import me.nathanfallet.reelay.api.responses.comments.CommentsResponse

/** [CommentsApiClient] backed by the shared Ktor [HttpClient]. */
class CommentsApiClientImpl(
    private val client: HttpClient,
) : CommentsApiClient {

    override suspend fun getAll(states: List<String>?, publicationId: Long?, accountId: Long?, limit: Int, offset: Int): CommentsResponse =
        client.get(CommentsApi(states?.joinToString(","), publicationId, accountId, limit, offset)).body()

    override suspend fun reply(id: Long, text: String, private: Boolean): CommentReplyResponse = client
        .post(CommentsApi.Id.Replies(CommentsApi.Id(id = id))) {
            contentType(ContentType.Application.Json)
            setBody(ReplyToCommentRequest(text, private))
        }
        .body()

    override suspend fun ignore(id: Long, ignored: Boolean): CommentResponse = client
        .post(CommentsApi.Id.Ignore(CommentsApi.Id(id = id))) {
            contentType(ContentType.Application.Json)
            setBody(IgnoreCommentRequest(ignored))
        }
        .body()

    override suspend fun poll(publicationId: Long): CommentsPollResponse =
        client.post(CommentsApi.Poll(CommentsApi(publicationId = publicationId))).body()

}
