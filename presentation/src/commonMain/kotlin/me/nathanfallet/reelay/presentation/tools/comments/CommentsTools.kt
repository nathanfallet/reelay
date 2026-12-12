package me.nathanfallet.reelay.presentation.tools.comments

import io.modelcontextprotocol.kotlin.sdk.server.Server
import me.nathanfallet.reelay.api.responses.comments.CommentsResponse
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.presentation.extensions.parseReplyStates
import me.nathanfallet.reelay.presentation.mappers.comments.toCommentReplyResponse
import me.nathanfallet.reelay.presentation.mappers.comments.toCommentResponse
import me.nathanfallet.reelay.presentation.routes.comments.CommentsRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.*

/** Registers the comment MCP tools. Shares [CommentsRoutesDependencies] with the HTTP routes. */
fun Server.commentsTools(dependencies: CommentsRoutesDependencies) = with(dependencies) {
    tool(
        name = "list_comments",
        description = "List the comments reelay collected (polled in the background), newest first, with the " +
                "answers sent from reelay. Filter by publication, account and reply state (UNANSWERED, REPLIED, " +
                "IGNORED, OWN = written by the account itself).",
        inputSchema = schema {
            integerProperty("publicationId", "Only this publication.")
            integerProperty("accountId", "Only this account.")
            stringProperty("states", "Comma-separated reply states.")
            integerProperty("limit", "How many (default 50).")
            integerProperty("offset", "How many to skip (default 0).")
        },
    ) { request ->
        val comments = listCommentsUseCase(
            request.long("publicationId"), request.long("accountId"), parseReplyStates(request.string("states")),
            request.int("limit") ?: 50, request.int("offset") ?: 0,
        )
        toolJson(CommentsResponse(comments.map { it.toCommentResponse() }))
    }
    tool(
        name = "list_unanswered_comments",
        description = "The comments nobody answered yet (not replied to, not ignored, not our own), newest first, " +
                "across every account or for one. Reply with reply_to_comment or dismiss with ignore_comment.",
        inputSchema = schema {
            integerProperty("accountId", "Only this account.")
            integerProperty("limit", "How many (default 50).")
        },
    ) { request ->
        val comments = listCommentsUseCase(null, request.long("accountId"), setOf(CommentReplyState.UNANSWERED), request.int("limit") ?: 50, 0)
        toolJson(CommentsResponse(comments.map { it.toCommentResponse() }))
    }
    tool(
        name = "reply_to_comment",
        description = "Reply to a comment: publicly (default) or privately (a DM to its author, where the platform " +
                "supports private replies and the comment is recent enough). The comment is then marked replied.",
        inputSchema = schema(required = listOf("commentId", "text")) {
            integerProperty("commentId", "The reelay comment id.")
            stringProperty("text", "The reply.")
            booleanProperty("private", "true to answer by private message instead.")
        },
    ) { request ->
        val id = request.requireLong("commentId")
        val reply = replyToCommentUseCase(id, request.requireString("text"), request.boolean("private") ?: false)
            ?: return@tool toolError("Comment $id not found.")
        toolJson(reply.toCommentReplyResponse())
    }
    tool(
        name = "ignore_comment",
        description = "Mark a comment as not needing an answer (ignored=false puts it back in the unanswered list).",
        inputSchema = schema(required = listOf("commentId")) {
            integerProperty("commentId", "The reelay comment id.")
            booleanProperty("ignored", "Default true.")
        },
    ) { request ->
        val id = request.requireLong("commentId")
        val comment = setCommentIgnoredUseCase(id, request.boolean("ignored") ?: true) ?: return@tool toolError("Comment $id not found.")
        toolJson(comment.toCommentResponse())
    }
}
