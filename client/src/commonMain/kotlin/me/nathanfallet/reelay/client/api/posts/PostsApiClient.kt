package me.nathanfallet.reelay.client.api.posts

import me.nathanfallet.reelay.api.requests.posts.ManualPublicationRequest
import me.nathanfallet.reelay.api.requests.posts.PostRequest
import me.nathanfallet.reelay.api.requests.posts.TriggerRequest
import me.nathanfallet.reelay.api.responses.posts.*
import me.nathanfallet.reelay.api.responses.publications.PublicationResponse

/** Posts, their triggers and the DM journal. */
interface PostsApiClient {
    suspend fun getAll(limit: Long = 50, offset: Long = 0): PostsResponse
    suspend fun get(id: Long): PostResponse
    suspend fun create(request: PostRequest): PostResponse
    suspend fun update(id: Long, request: PostRequest): PostResponse
    suspend fun cancel(id: Long): PostResponse
    suspend fun delete(id: Long)
    suspend fun registerManualPublication(id: Long, request: ManualPublicationRequest): PublicationResponse
    suspend fun triggers(id: Long): TriggersResponse
    suspend fun createTrigger(id: Long, request: TriggerRequest): TriggerResponse
    suspend fun setTriggerActive(triggerId: Long, active: Boolean): TriggerResponse
    suspend fun deleteTrigger(triggerId: Long)
    suspend fun dmLog(postId: Long? = null, limit: Int = 50, offset: Int = 0): DeliveriesResponse
}
