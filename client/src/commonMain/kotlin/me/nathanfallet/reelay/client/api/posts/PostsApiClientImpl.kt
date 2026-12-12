package me.nathanfallet.reelay.client.api.posts

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.resources.*
import io.ktor.client.request.*
import io.ktor.http.*
import me.nathanfallet.reelay.api.requests.posts.ManualPublicationRequest
import me.nathanfallet.reelay.api.requests.posts.PostRequest
import me.nathanfallet.reelay.api.requests.posts.SetTriggerActiveRequest
import me.nathanfallet.reelay.api.requests.posts.TriggerRequest
import me.nathanfallet.reelay.api.resources.posts.DmLogApi
import me.nathanfallet.reelay.api.resources.posts.PostsApi
import me.nathanfallet.reelay.api.resources.posts.TriggerApi
import me.nathanfallet.reelay.api.responses.posts.*
import me.nathanfallet.reelay.api.responses.publications.PublicationResponse

/** [PostsApiClient] backed by the shared Ktor [HttpClient]. */
class PostsApiClientImpl(
    private val client: HttpClient,
) : PostsApiClient {

    private fun post(id: Long) = PostsApi.Id(id = id)

    override suspend fun getAll(limit: Long, offset: Long): PostsResponse = client.get(PostsApi(limit, offset)).body()

    override suspend fun get(id: Long): PostResponse = client.get(post(id)).body()

    override suspend fun create(request: PostRequest): PostResponse = client
        .post(PostsApi()) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

    override suspend fun update(id: Long, request: PostRequest): PostResponse = client
        .put(post(id)) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

    override suspend fun cancel(id: Long): PostResponse = client.post(PostsApi.Id.Cancel(post(id))).body()

    override suspend fun delete(id: Long) {
        client.delete(post(id))
    }

    override suspend fun registerManualPublication(id: Long, request: ManualPublicationRequest): PublicationResponse = client
        .post(PostsApi.Id.ManualPublications(post(id))) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

    override suspend fun triggers(id: Long): TriggersResponse = client.get(PostsApi.Id.Triggers(post(id))).body()

    override suspend fun createTrigger(id: Long, request: TriggerRequest): TriggerResponse = client
        .post(PostsApi.Id.Triggers(post(id))) {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        .body()

    override suspend fun setTriggerActive(triggerId: Long, active: Boolean): TriggerResponse = client
        .put(TriggerApi(triggerId)) {
            contentType(ContentType.Application.Json)
            setBody(SetTriggerActiveRequest(active))
        }
        .body()

    override suspend fun deleteTrigger(triggerId: Long) {
        client.delete(TriggerApi(triggerId))
    }

    override suspend fun dmLog(postId: Long?, limit: Int, offset: Int): DeliveriesResponse =
        client.get(DmLogApi(postId, limit, offset)).body()

}
