package me.nathanfallet.reelay.presentation.tools.posts

import io.modelcontextprotocol.kotlin.sdk.server.Server
import me.nathanfallet.reelay.api.responses.posts.DeliveriesResponse
import me.nathanfallet.reelay.api.responses.posts.TriggersResponse
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.presentation.mappers.posts.toDeliveryResponse
import me.nathanfallet.reelay.presentation.mappers.posts.toResponse
import me.nathanfallet.reelay.presentation.mappers.posts.toTriggerResponse
import me.nathanfallet.reelay.presentation.routes.posts.PostsRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.*

/** Registers the comment-to-DM trigger MCP tools. Shares [PostsRoutesDependencies] with the HTTP routes. */
fun Server.triggersTools(dependencies: PostsRoutesDependencies) = with(dependencies) {
    tool(
        name = "create_comment_trigger",
        description = "On a post, send a private message to anyone who comments a keyword (whole word, any case), " +
                "once per person, within the platform's private-reply window. Optionally also reply publicly to " +
                "the comment (e.g. \"Sent you a DM!\"), only once the DM went out. The post's platforms must " +
                "support private replies.",
        inputSchema = schema(required = listOf("postId", "keyword", "dmMessage")) {
            integerProperty("postId", "The post id.")
            stringProperty("keyword", "The word to look for in comments.")
            stringProperty("dmMessage", "The private message (a link is fine).")
            stringProperty("publicReply", "Optional public reply to the comment once the DM is sent.")
        },
    ) { request ->
        val postId = request.requireLong("postId")
        val trigger = createCommentTriggerUseCase(
            CommentTriggerPayload(postId, request.requireString("keyword"), request.requireString("dmMessage"), request.string("publicReply"))
        ) ?: return@tool toolError("Post $postId not found.")
        toolJson(trigger.toTriggerResponse())
    }
    tool(
        name = "list_comment_triggers",
        description = "List a post's comment-to-DM triggers.",
        inputSchema = schema(required = listOf("postId")) { integerProperty("postId", "The post id.") },
    ) { request ->
        toolJson(TriggersResponse(listCommentTriggersUseCase(request.requireLong("postId")).map { it.toTriggerResponse() }))
    }
    tool(
        name = "set_comment_trigger_active",
        description = "Pause (active=false) or resume (active=true) a comment-to-DM trigger.",
        inputSchema = schema(required = listOf("triggerId", "active")) {
            integerProperty("triggerId", "The trigger id.")
            booleanProperty("active", "true to resume, false to pause.")
        },
    ) { request ->
        val id = request.requireLong("triggerId")
        val active = request.boolean("active") ?: return@tool toolError("An \"active\" argument (true or false) is required.")
        val trigger = setCommentTriggerActiveUseCase(id, active) ?: return@tool toolError("Trigger $id not found.")
        toolJson(trigger.toTriggerResponse())
    }
    tool(
        name = "delete_comment_trigger",
        description = "Delete a comment-to-DM trigger. Its DM log stays.",
        inputSchema = schema(required = listOf("triggerId")) { integerProperty("triggerId", "The trigger id.") },
    ) { request ->
        val id = request.requireLong("triggerId")
        if (deleteCommentTriggerUseCase(id)) toolText("Trigger $id deleted.") else toolError("Trigger $id not found.")
    }
    tool(
        name = "get_dm_log",
        description = "The DM log: every private message sent (or that failed) by comment triggers, newest first, " +
                "with the person, the comment, the status, the error if any, and dmSeenAt once the person opened it " +
                "(Instagram read receipt, needs the messaging_seen webhook). For one post or all, with a summary: " +
                "DMs sent, failed, pending and seen.",
        inputSchema = schema {
            integerProperty("postId", "Only this post.")
            integerProperty("limit", "How many (default 50).")
            integerProperty("offset", "How many to skip (default 0).")
        },
    ) { request ->
        val deliveries = listTriggerDeliveriesUseCase(request.long("postId"), request.int("limit") ?: 50, request.int("offset") ?: 0)
        val summary = listTriggerDeliveriesUseCase.summary(request.long("postId"))
        toolJson(DeliveriesResponse(deliveries.map { it.toDeliveryResponse() }, summary.toResponse()))
    }
}
