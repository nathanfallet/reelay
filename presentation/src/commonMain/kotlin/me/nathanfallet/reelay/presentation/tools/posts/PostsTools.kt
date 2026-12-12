package me.nathanfallet.reelay.presentation.tools.posts

import io.modelcontextprotocol.kotlin.sdk.server.Server
import kotlinx.serialization.json.JsonObjectBuilder
import me.nathanfallet.reelay.api.requests.posts.PostRequest
import me.nathanfallet.reelay.api.responses.posts.PostsResponse
import me.nathanfallet.reelay.presentation.extensions.toPayload
import me.nathanfallet.reelay.presentation.mappers.posts.toPostResponse
import me.nathanfallet.reelay.presentation.mappers.publications.toPublicationResponse
import me.nathanfallet.reelay.presentation.routes.posts.PostsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.publications.PublicationsRoutesDependencies
import me.nathanfallet.reelay.presentation.tools.*

private fun JsonObjectBuilder.postProperties() {
    stringProperty("caption", "The caption, hashtags included or not.")
    arrayProperty("hashtags", "string", "Hashtags appended to the caption (with or without #).")
    arrayProperty("mediaIds", "integer", "Media ids in display order: one video makes a reel/short, several media a carousel.")
    stringProperty("title", "Title, used by platforms that have one (YouTube).")
    integerProperty("coverMediaId", "An image media used as the cover, where the platform allows it.")
    integerProperty("thumbOffsetMs", "Cover frame of the video, in milliseconds from the start.")
    booleanProperty("aiGenerated", "Label the post as AI-generated where the platform supports it.")
    stringProperty("trialReel", "Instagram trial reel: MANUAL or SS_PERFORMANCE (graduates on its own). Omit for a regular reel.")
    booleanProperty("shareToFeed", "Instagram: also show the reel in the feed (default true).")
    stringProperty("scheduledAt", "ISO-8601 instant to publish at, e.g. 2026-03-01T18:00:00Z. Omit to publish now.")
    arrayProperty("accountIds", "integer", "Accounts to publish to (see list_accounts).")
}

/** Registers the post MCP tools. Shares [PostsRoutesDependencies] with the HTTP routes. */
fun Server.postsTools(
    dependencies: PostsRoutesDependencies,
    publications: PublicationsRoutesDependencies,
) = with(dependencies) {
    tool(
        name = "create_post",
        description = "Create a post and publish it now or at scheduledAt, on one or more accounts (one publication " +
                "per account). Every account's cadence guard is checked first: a refusal explains why and gives " +
                "the next allowed time. Media are checked against each platform's limits. Without accountIds the " +
                "post is kept as a draft. Upload media first with upload_media.",
        inputSchema = schema(required = listOf("caption", "mediaIds")) { postProperties() },
    ) { request ->
        val body = request.decode<PostRequest>()
        toolJson(createPostUseCase(body.toPayload(), body.accountIds.orEmpty()).toPostResponse())
    }
    tool(
        name = "update_post",
        description = "Change a post that is not published yet (content, time, accounts). Give the whole post " +
                "(caption and mediaIds); accountIds omitted keeps the current accounts. Refused once publishing started.",
        inputSchema = schema(required = listOf("postId", "caption", "mediaIds")) {
            integerProperty("postId", "The post id.")
            postProperties()
        },
    ) { request ->
        val postId = request.requireLong("postId")
        val body = request.decode<PostRequest>()
        val post = updatePostUseCase(postId, body.toPayload(), body.accountIds)
            ?: return@tool toolError("Post $postId not found.")
        toolJson(post.toPostResponse())
    }
    tool(
        name = "cancel_post",
        description = "Cancel the publications of a post that are not live yet (all accounts, or the given ones).",
        inputSchema = schema(required = listOf("postId")) {
            integerProperty("postId", "The post id.")
            arrayProperty("accountIds", "integer", "Only cancel on these accounts.")
        },
    ) { request ->
        val postId = request.requireLong("postId")
        val post = cancelPostUseCase(postId, request.longList("accountIds"))
            ?: return@tool toolError("Post $postId not found.")
        toolJson(post.toPostResponse())
    }
    tool(
        name = "delete_post",
        description = "Delete a post that never went live, with its publications. Live posts stay, for their history.",
        inputSchema = schema(required = listOf("postId")) { integerProperty("postId", "The post id.") },
    ) { request ->
        val postId = request.requireLong("postId")
        if (deletePostUseCase(postId)) toolText("Post $postId deleted.") else toolError("Post $postId not found.")
    }
    tool(
        name = "get_post",
        description = "Get a post with its media and its publications (state, platform URL, last error, schedule).",
        inputSchema = schema(required = listOf("postId")) { integerProperty("postId", "The post id.") },
    ) { request ->
        val postId = request.requireLong("postId")
        val post = getPostUseCase(postId) ?: return@tool toolError("Post $postId not found.")
        toolJson(post.toPostResponse())
    }
    tool(
        name = "list_posts",
        description = "List posts, newest first, with their publications.",
        inputSchema = schema {
            integerProperty("limit", "How many (default 20).")
            integerProperty("offset", "How many to skip (default 0).")
        },
    ) { request ->
        val posts = listPostsUseCase(request.long("limit") ?: 20, request.long("offset") ?: 0)
        toolJson(PostsResponse(posts.map { it.toPostResponse() }))
    }
    tool(
        name = "retry_publication",
        description = "Retry a FAILED publication now (after fixing what its error said).",
        inputSchema = schema(required = listOf("publicationId")) { integerProperty("publicationId", "The publication id.") },
    ) { request ->
        val id = request.requireLong("publicationId")
        val publication = publications.retryPublicationUseCase(id) ?: return@tool toolError("Publication $id not found.")
        toolJson(publication.toPublicationResponse())
    }
    tool(
        name = "register_manual_publication",
        description = "Tell reelay that a post was published by hand (or from an inbox draft) on an account, so it " +
                "tracks its metrics and comments. reference is the post's URL or id on the platform.",
        inputSchema = schema(required = listOf("postId", "accountId", "reference")) {
            integerProperty("postId", "The reelay post id.")
            integerProperty("accountId", "The account it was published on.")
            stringProperty("reference", "The post's URL or id on the platform.")
        },
    ) { request ->
        val postId = request.requireLong("postId")
        val accountId = request.requireLong("accountId")
        val publication = registerManualPublicationUseCase(postId, accountId, request.requireString("reference"))
            ?: return@tool toolError("Post $postId or account $accountId not found.")
        toolJson(publication.toPublicationResponse())
    }
}
