package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.http.*
import io.ktor.server.freemarker.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.presentation.views.*

/** The comments inbox: unanswered first, with reply and ignore. */
fun Route.commentsWebRoutes(dependencies: DashboardWebRoutesDependencies) = with(dependencies) {
    get("/comments") {
        val format = runtimeSettings.webFormat()
        val state = call.request.queryParameters["state"]?.uppercase()
        val states = when (state) {
            "ALL" -> null
            null, "" -> setOf(CommentReplyState.UNANSWERED)
            else -> CommentReplyState.entries.firstOrNull { it.name == state }?.let { setOf(it) } ?: setOf(CommentReplyState.UNANSWERED)
        }
        val current = states?.single()?.name ?: "ALL"
        val byId = accounts.listAccountsUseCase().associateBy { it.id }
        val stats = publications.listPublicationStatsUseCase(ALL_STATES, limit = 1000)
        val postIds = stats.associate { it.publication.id to it.publication.postId }
        val postLabels = stats.mapNotNull { s -> s.post?.let { it.id to excerpt(it.title ?: it.caption, 50) } }.toMap()
        call.respond(
            FreeMarkerContent(
                "comments.ftl",
                mapOf(
                    "view" to CommentsView(
                        layout = LayoutView("Comments", "comments"),
                        filters = (listOf("UNANSWERED", "REPLIED", "IGNORED", "OWN", "ALL")).map {
                            FilterView(words(it), "/comments?state=${it.lowercase()}", it == current)
                        },
                        comments = comments.listCommentsUseCase(states = states, limit = 200)
                            .map { it.toView(format, byId, postIds, postLabels) },
                        notice = call.notice(),
                    )
                ),
            )
        )
    }
    post("/comments/{id}/reply") {
        val params = call.receiveParameters()
        val back = params["back"]?.takeIf { it.startsWith("/") && !it.startsWith("//") } ?: "/comments"
        webAction(back) {
            val text = params["text"]?.trim().orEmpty()
            if (text.isEmpty()) throw IllegalArgumentException("Write a reply first.")
            val private = params["private"] == "on"
            comments.replyToCommentUseCase(call.longParameter("id"), text, private) ?: throw IllegalArgumentException("Comment not found.")
            if (private) "Private reply sent." else "Reply posted."
        }
    }
    post("/comments/{id}/ignore") {
        val params = call.receiveParameters()
        val back = params["back"]?.takeIf { it.startsWith("/") && !it.startsWith("//") } ?: "/comments"
        webAction(back) {
            val ignored = params["ignored"] != "false"
            comments.setCommentIgnoredUseCase(call.longParameter("id"), ignored) ?: throw IllegalArgumentException("Comment not found.")
            if (ignored) "Comment ignored." else "Comment back in the unanswered list."
        }
    }
}
