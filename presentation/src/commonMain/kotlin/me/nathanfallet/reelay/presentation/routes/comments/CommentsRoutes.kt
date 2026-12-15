package me.nathanfallet.reelay.presentation.routes.comments

import io.ktor.http.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.api.requests.comments.IgnoreCommentRequest
import me.nathanfallet.reelay.api.requests.comments.ReplyToCommentRequest
import me.nathanfallet.reelay.api.resources.comments.CommentsApi
import me.nathanfallet.reelay.api.responses.comments.CommentsPollResponse
import me.nathanfallet.reelay.api.responses.comments.CommentsResponse
import me.nathanfallet.reelay.domain.usecases.comments.ListCommentsUseCase
import me.nathanfallet.reelay.domain.usecases.comments.PollCommentsUseCase
import me.nathanfallet.reelay.domain.usecases.comments.ReplyToCommentUseCase
import me.nathanfallet.reelay.domain.usecases.comments.SetCommentIgnoredUseCase
import me.nathanfallet.reelay.presentation.extensions.parseReplyStates
import me.nathanfallet.reelay.presentation.extensions.postAction
import me.nathanfallet.reelay.presentation.mappers.comments.toCommentReplyResponse
import me.nathanfallet.reelay.presentation.mappers.comments.toCommentResponse

/** Use cases the comment surfaces need. Shared by the HTTP routes here and the MCP tools. */
data class CommentsRoutesDependencies(
    val listCommentsUseCase: ListCommentsUseCase,
    val replyToCommentUseCase: ReplyToCommentUseCase,
    val setCommentIgnoredUseCase: SetCommentIgnoredUseCase,
    val pollCommentsUseCase: PollCommentsUseCase,
)

fun Route.commentsRoutes(dependencies: CommentsRoutesDependencies) = with(dependencies) {
    get<CommentsApi> { params ->
        val comments = listCommentsUseCase(params.publicationId, params.accountId, parseReplyStates(params.states), params.limit, params.offset)
        call.respond(CommentsResponse(comments.map { it.toCommentResponse() }))
    }
    post<CommentsApi.Id.Replies, ReplyToCommentRequest> { params, request ->
        val reply = replyToCommentUseCase(params.parent.id, request.text, request.private)
            ?: return@post call.respond(HttpStatusCode.NotFound, "Comment ${params.parent.id} not found")
        call.respond(HttpStatusCode.Created, reply.toCommentReplyResponse())
    }
    postAction<CommentsApi.Poll> { params ->
        val publicationId = params.parent.publicationId
            ?: return@postAction call.respond(HttpStatusCode.BadRequest, "publicationId is required.")
        val result = pollCommentsUseCase(publicationId)
        call.respond(CommentsPollResponse(publicationId, result.newComments, result.error))
    }
    post<CommentsApi.Id.Ignore, IgnoreCommentRequest> { params, request ->
        val comment = setCommentIgnoredUseCase(params.parent.id, request.ignored)
            ?: return@post call.respond(HttpStatusCode.NotFound, "Comment ${params.parent.id} not found")
        call.respond(comment.toCommentResponse())
    }
}
