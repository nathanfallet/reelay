package me.nathanfallet.reelay.presentation.routes.posts

import io.ktor.http.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.api.requests.posts.ManualPublicationRequest
import me.nathanfallet.reelay.api.requests.posts.PostRequest
import me.nathanfallet.reelay.api.requests.posts.SetTriggerActiveRequest
import me.nathanfallet.reelay.api.requests.posts.TriggerRequest
import me.nathanfallet.reelay.api.resources.posts.DmLogApi
import me.nathanfallet.reelay.api.resources.posts.PostsApi
import me.nathanfallet.reelay.api.resources.posts.TriggerApi
import me.nathanfallet.reelay.api.responses.posts.DeliveriesResponse
import me.nathanfallet.reelay.api.responses.posts.PostsResponse
import me.nathanfallet.reelay.api.responses.posts.TriggersResponse
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.usecases.comments.*
import me.nathanfallet.reelay.domain.usecases.posts.*
import me.nathanfallet.reelay.domain.usecases.publications.RegisterManualPublicationUseCase
import me.nathanfallet.reelay.presentation.extensions.postAction
import me.nathanfallet.reelay.presentation.extensions.toPayload
import me.nathanfallet.reelay.presentation.mappers.posts.toDeliveryResponse
import me.nathanfallet.reelay.presentation.mappers.posts.toResponse
import me.nathanfallet.reelay.presentation.mappers.posts.toPostResponse
import me.nathanfallet.reelay.presentation.mappers.posts.toTriggerResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toPublicationResponse

/** Use cases the post surfaces need. Shared by the HTTP routes here and the MCP tools. */
data class PostsRoutesDependencies(
    val listPostsUseCase: ListPostsUseCase,
    val getPostUseCase: GetPostUseCase,
    val createPostUseCase: CreatePostUseCase,
    val updatePostUseCase: UpdatePostUseCase,
    val cancelPostUseCase: CancelPostUseCase,
    val deletePostUseCase: DeletePostUseCase,
    val registerManualPublicationUseCase: RegisterManualPublicationUseCase,
    val createCommentTriggerUseCase: CreateCommentTriggerUseCase,
    val listCommentTriggersUseCase: ListCommentTriggersUseCase,
    val setCommentTriggerActiveUseCase: SetCommentTriggerActiveUseCase,
    val deleteCommentTriggerUseCase: DeleteCommentTriggerUseCase,
    val listTriggerDeliveriesUseCase: ListTriggerDeliveriesUseCase,
)

fun Route.postsRoutes(dependencies: PostsRoutesDependencies) = with(dependencies) {
    get<PostsApi> { params ->
        call.respond(PostsResponse(listPostsUseCase(params.limit, params.offset).map { it.toPostResponse() }))
    }
    post<PostsApi, PostRequest> { _, request ->
        val post = createPostUseCase(request.toPayload(), request.accountIds.orEmpty())
        call.respond(HttpStatusCode.Created, post.toPostResponse())
    }
    get<PostsApi.Id> { params ->
        val post = getPostUseCase(params.id) ?: return@get call.respond(HttpStatusCode.NotFound, "Post ${params.id} not found")
        call.respond(post.toPostResponse())
    }
    put<PostsApi.Id, PostRequest> { params, request ->
        val post = updatePostUseCase(params.id, request.toPayload(), request.accountIds)
            ?: return@put call.respond(HttpStatusCode.NotFound, "Post ${params.id} not found")
        call.respond(post.toPostResponse())
    }
    delete<PostsApi.Id> { params ->
        if (deletePostUseCase(params.id)) call.respond(HttpStatusCode.NoContent)
        else call.respond(HttpStatusCode.NotFound, "Post ${params.id} not found")
    }
    postAction<PostsApi.Id.Cancel> { params ->
        val post = cancelPostUseCase(params.parent.id)
            ?: return@postAction call.respond(HttpStatusCode.NotFound, "Post ${params.parent.id} not found")
        call.respond(post.toPostResponse())
    }
    post<PostsApi.Id.ManualPublications, ManualPublicationRequest> { params, request ->
        val publication = registerManualPublicationUseCase(params.parent.id, request.accountId, request.reference)
            ?: return@post call.respond(HttpStatusCode.NotFound, "Post ${params.parent.id} or account ${request.accountId} not found")
        call.respond(HttpStatusCode.Created, publication.toPublicationResponse())
    }
    get<PostsApi.Id.Triggers> { params ->
        call.respond(TriggersResponse(listCommentTriggersUseCase(params.parent.id).map { it.toTriggerResponse() }))
    }
    post<PostsApi.Id.Triggers, TriggerRequest> { params, request ->
        val trigger = createCommentTriggerUseCase(
            CommentTriggerPayload(params.parent.id, request.keyword, request.dmMessage, request.publicReply)
        ) ?: return@post call.respond(HttpStatusCode.NotFound, "Post ${params.parent.id} not found")
        call.respond(HttpStatusCode.Created, trigger.toTriggerResponse())
    }
    put<TriggerApi, SetTriggerActiveRequest> { params, request ->
        val trigger = setCommentTriggerActiveUseCase(params.id, request.active)
            ?: return@put call.respond(HttpStatusCode.NotFound, "Trigger ${params.id} not found")
        call.respond(trigger.toTriggerResponse())
    }
    delete<TriggerApi> { params ->
        if (deleteCommentTriggerUseCase(params.id)) call.respond(HttpStatusCode.NoContent)
        else call.respond(HttpStatusCode.NotFound, "Trigger ${params.id} not found")
    }
    get<DmLogApi> { params ->
        call.respond(
            DeliveriesResponse(
                listTriggerDeliveriesUseCase(params.postId, params.limit, params.offset).map { it.toDeliveryResponse() },
                listTriggerDeliveriesUseCase.summary(params.postId).toResponse(),
            )
        )
    }
}
