package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.freemarker.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.CancellationException
import me.nathanfallet.reelay.domain.models.comments.CommentTriggerPayload
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.services.ImportedMedia
import me.nathanfallet.reelay.presentation.extensions.parseTrialReel
import me.nathanfallet.reelay.presentation.routes.media.MAX_UPLOAD_BYTES
import me.nathanfallet.reelay.presentation.routes.media.chunks
import me.nathanfallet.reelay.presentation.views.*

/** The post pages: the list, the new-post form (with uploads) and a post's page with its actions. */
fun Route.postsWebRoutes(dependencies: DashboardWebRoutesDependencies) = with(dependencies) {
    get("/posts") {
        val format = runtimeSettings.webFormat()
        val list = posts.listPostsUseCase(200, 0)
        call.respond(
            FreeMarkerContent(
                "posts.ftl",
                mapOf(
                    "view" to PostsView(
                        layout = LayoutView("Posts", "posts"),
                        posts = list.map { detail ->
                            val post = detail.post
                            val time = detail.publications.mapNotNull { it.publishedAt }.minOrNull()
                                ?: detail.publications.minOfOrNull { it.scheduledAt } ?: post.scheduledAt ?: post.createdAt
                            PostRowView(
                                id = post.id,
                                label = excerpt(post.title ?: post.caption),
                                // A post found on the account by the import, not published through reelay.
                                status = if (detail.publications.isNotEmpty() && detail.publications.all { it.method == PublicationMethod.IMPORTED }) {
                                    "Imported"
                                } else words(detail.status.name),
                                statusClass = stateClass(detail.status.name),
                                platforms = detail.publications.map { it.platform.label }.distinct().joinToString(", ").ifEmpty { "—" },
                                time = format.time(time),
                                timeSort = time.toEpochMilliseconds(),
                                mediaCount = post.mediaIds.size,
                            )
                        },
                        notice = call.notice(),
                    )
                ),
            )
        )
    }

    suspend fun RoutingContext.renderNewPost(form: NewPostForm, error: String?) {
        val format = runtimeSettings.webFormat()
        call.respond(
            FreeMarkerContent(
                "post_new.ftl",
                mapOf(
                    "view" to NewPostView(
                        layout = LayoutView("New post", "posts"),
                        accounts = accounts.listAccountsUseCase().map {
                            AccountOptionView(it.id, "@${it.username} · ${it.platform.label}", it.id in form.accountIds)
                        },
                        media = media.listMediaUseCase(100, 0).map { it.toView(format, it.id in form.mediaIds) },
                        title = form.title,
                        caption = form.caption,
                        hashtags = form.hashtags,
                        scheduledAt = form.scheduledAt,
                        aiGenerated = form.aiGenerated,
                        trialReel = form.trialReel,
                        shareToFeed = form.shareToFeed,
                        timeZone = format.zone.id,
                        error = error,
                    )
                ),
            )
        )
    }

    get("/posts/new") {
        renderNewPost(NewPostForm(), null)
    }
    post("/posts/new") {
        val format = runtimeSettings.webFormat()
        val form = NewPostForm()
        // Files first, in the order they were picked, then the media chosen from the library.
        val uploadedIds = mutableListOf<Long>()
        try {
            call.receiveMultipart(formFieldLimit = MAX_UPLOAD_BYTES).forEachPart { part ->
                try {
                    when (part) {
                        is PartData.FormItem -> form.read(part.name.orEmpty(), part.value)
                        is PartData.FileItem -> if (!part.originalFileName.isNullOrBlank()) {
                            val type = part.contentType?.withoutParameters()?.toString() ?: "application/octet-stream"
                            uploadedIds += media.uploadMediaUseCase(ImportedMedia(part.originalFileName!!, type, part.chunks())).asset.id
                        }
                        else -> {}
                    }
                } finally {
                    part.dispose()
                }
            }
            form.mediaIds.addAll(0, uploadedIds)
            val payload = PostPayload(
                title = form.title.takeIf { it.isNotBlank() },
                caption = form.caption,
                hashtags = form.hashtags.split(" ", ",", "\n").map { it.trim().trimStart('#') }.filter { it.isNotEmpty() },
                mediaIds = form.mediaIds.distinct(),
                options = PostOptions(
                    aiGenerated = form.aiGenerated,
                    trialReel = parseTrialReel(form.trialReel),
                    shareToFeed = form.shareToFeed,
                ),
                scheduledAt = format.parseInputTime(form.scheduledAt),
            )
            val created = posts.createPostUseCase(payload, form.accountIds.toList())
            val message = if (payload.scheduledAt == null && form.accountIds.isNotEmpty()) "Post created: publishing now." else "Post created."
            call.respondRedirect("/posts/${created.post.id}?ok=${message.encodeURLParameter()}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            renderNewPost(form, e.message)
        } catch (e: IllegalStateException) {
            renderNewPost(form, e.message)
        } catch (e: PlatformException) {
            renderNewPost(form, e.message)
        }
    }

    get("/posts/{id}") {
        val id = call.parameters["id"]?.toLongOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
        val detail = posts.getPostUseCase(id) ?: return@get call.respond(HttpStatusCode.NotFound)
        val format = runtimeSettings.webFormat()
        val post = detail.post
        val accountList = accounts.listAccountsUseCase()
        val byId = accountList.associateBy { it.id }
        val label = excerpt(post.title ?: post.caption)
        val metrics = detail.publications.associate { it.id to publications.getPublicationMetricsUseCase(it.id) }
        val postIds = detail.publications.associate { it.id to post.id }
        val commentList = detail.publications.flatMap { comments.listCommentsUseCase(publicationId = it.id, limit = 200) }
            .sortedByDescending { it.comment.postedAt }
        val privateReplyPlatforms = accounts.listPlatformsUseCase()
            .filter { Capability.PRIVATE_REPLY in it.capabilities }.map { it.platform }.toSet()
        val states = detail.publications.map { it.state }.toSet()
        fun accountLabel(accountId: Long) = byId[accountId]?.let { "@${it.username} · ${it.platform.label}" } ?: "account $accountId"

        call.respond(
            FreeMarkerContent(
                "post.ftl",
                mapOf(
                    "view" to PostDetailView(
                        layout = LayoutView(label, "posts"),
                        id = post.id,
                        title = post.title,
                        caption = post.caption,
                        hashtags = post.hashtags.joinToString(" ") { "#" + it.trimStart('#') },
                        options = listOfNotNull(
                            "AI-generated label".takeIf { post.options.aiGenerated },
                            post.options.trialReel?.let { "Trial reel (${words(it.name)})" },
                            "Not shared to the feed".takeIf { !post.options.shareToFeed },
                        ),
                        status = words(detail.status.name),
                        statusClass = stateClass(detail.status.name),
                        scheduledAt = post.scheduledAt?.let { format.time(it) } ?: "now",
                        created = format.time(post.createdAt),
                        media = post.mediaIds.mapNotNull { media.getMediaUseCase(it) }.map { it.toView(format, false) },
                        publications = detail.publications.map {
                            it.toRow(format, byId[it.accountId], label, metrics[it.id].orEmpty().lastOrNull())
                        },
                        curveJson = detail.publications.firstOrNull { it.state == PublicationState.PUBLISHED }
                            ?.let { curveChartJson(publications.getViewsCurveUseCase(it.id)) },
                        chartJson = growthChartJson(detail.publications.map { accountLabel(it.accountId) to metrics[it.id].orEmpty() }),
                        retentionJson = retentionChartJson(detail.publications.mapNotNull { publication ->
                            publications.listRetentionCurvesUseCase(publication.id).firstOrNull()?.let { accountLabel(publication.accountId) to it }
                        }),
                        snapshots = detail.publications.flatMap { publication ->
                            metrics[publication.id].orEmpty().map { s ->
                                SnapshotRowView(
                                    account = accountLabel(publication.accountId),
                                    checkpoint = s.checkpoint ?: "manual",
                                    captured = format.time(s.capturedAt),
                                    views = format.number(s.values.views),
                                    reach = format.number(s.values.reach),
                                    likes = format.number(s.values.likes),
                                    comments = format.number(s.values.comments),
                                    shares = format.number(s.values.shares),
                                    saves = format.number(s.values.saves),
                                    averageWatch = format.seconds(s.values.averageWatchTimeSeconds),
                                    completion = format.percent(s.values.completionRate),
                                )
                            }
                        }.reversed(),
                        triggers = posts.listCommentTriggersUseCase(post.id).map {
                            TriggerView(it.id, it.keyword, it.dmMessage, it.publicReply, it.active)
                        },
                        deliveries = posts.listTriggerDeliveriesUseCase(post.id, 100, 0).map {
                            DeliveryView(
                                recipient = it.recipientUsername?.let { name -> "@$name" } ?: it.recipientKey,
                                dmStatus = words(it.dmStatus.name),
                                dmClass = stateClass(it.dmStatus.name),
                                dmError = it.dmError,
                                publicReplyStatus = it.publicReplyStatus?.let { s -> words(s.name) },
                                publicReplyError = it.publicReplyError,
                                time = format.time(it.createdAt),
                                seen = it.dmSeenAt?.let { at -> format.time(at) },
                            )
                        },
                        deliverySummary = posts.listTriggerDeliveriesUseCase.summary(post.id).let {
                            listOfNotNull(
                                "${it.sent} sent", "${it.seen} seen",
                                it.failed.takeIf { n -> n > 0 }?.let { n -> "$n failed" },
                                it.pending.takeIf { n -> n > 0 }?.let { n -> "$n pending" },
                            ).joinToString(" · ")
                        },
                        comments = commentList.map { it.toView(format, byId, postIds, mapOf(post.id to label)) },
                        accounts = accountList.map { AccountOptionView(it.id, "@${it.username} · ${it.platform.label}", false) },
                        canCancel = states.any { it in setOf(PublicationState.SCHEDULED, PublicationState.QUEUED, PublicationState.FAILED) },
                        canDelete = states.none { it in setOf(PublicationState.PUBLISHED, PublicationState.AWAITING_CREATOR, PublicationState.PUBLISHING) },
                        supportsTriggers = detail.publications.any { it.platform in privateReplyPlatforms },
                        notice = call.notice(),
                    )
                ),
            )
        )
    }

    post("/posts/{id}/cancel") {
        val id = call.longParameter("id")
        webAction("/posts/$id") {
            posts.cancelPostUseCase(id) ?: throw IllegalArgumentException("Post not found.")
            "Upcoming publications cancelled."
        }
    }
    post("/posts/{id}/delete") {
        val id = call.longParameter("id")
        try {
            if (!posts.deletePostUseCase(id)) throw IllegalArgumentException("Post not found.")
        } catch (e: IllegalStateException) {
            if (e is CancellationException) throw e
            return@post call.respondRedirect("/posts/$id?error=${e.message.orEmpty().encodeURLParameter()}")
        } catch (e: IllegalArgumentException) {
            return@post call.respondRedirect("/posts/$id?error=${e.message.orEmpty().encodeURLParameter()}")
        }
        call.respondRedirect("/posts?ok=${"Post $id deleted.".encodeURLParameter()}")
    }
    post("/posts/{id}/publications/{publicationId}/retry") {
        val id = call.longParameter("id")
        webAction("/posts/$id") {
            publications.retryPublicationUseCase(call.longParameter("publicationId")) ?: throw IllegalArgumentException("Publication not found.")
            "Publication queued again."
        }
    }
    post("/posts/{id}/publications/{publicationId}/refresh") {
        val id = call.longParameter("id")
        webAction("/posts/$id") {
            publications.captureSnapshotUseCase(call.longParameter("publicationId"), scheduled = false)
                ?: throw IllegalArgumentException("This publication is not live.")
            "Metrics refreshed."
        }
    }
    post("/posts/{id}/manual") {
        val id = call.longParameter("id")
        val params = call.receiveParameters()
        webAction("/posts/$id") {
            val accountId = params["accountId"]?.toLongOrNull() ?: throw IllegalArgumentException("Choose an account.")
            val reference = params["reference"]?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("Give the post's URL or id.")
            posts.registerManualPublicationUseCase(id, accountId, reference.trim()) ?: throw IllegalArgumentException("Post or account not found.")
            "Publication registered: its metrics and comments are now tracked."
        }
    }
    post("/posts/{id}/triggers") {
        val id = call.longParameter("id")
        val params = call.receiveParameters()
        webAction("/posts/$id") {
            posts.createCommentTriggerUseCase(
                CommentTriggerPayload(
                    postId = id,
                    keyword = params["keyword"].orEmpty(),
                    dmMessage = params["dmMessage"].orEmpty(),
                    publicReply = params["publicReply"]?.takeIf { it.isNotBlank() },
                )
            ) ?: throw IllegalArgumentException("Post not found.")
            "Trigger created."
        }
    }
    post("/posts/{id}/triggers/{triggerId}/active") {
        val id = call.longParameter("id")
        val params = call.receiveParameters()
        webAction("/posts/$id") {
            val active = params["active"] == "true"
            posts.setCommentTriggerActiveUseCase(call.longParameter("triggerId"), active) ?: throw IllegalArgumentException("Trigger not found.")
            if (active) "Trigger resumed." else "Trigger paused."
        }
    }
    post("/posts/{id}/triggers/{triggerId}/delete") {
        val id = call.longParameter("id")
        webAction("/posts/$id") {
            if (!posts.deleteCommentTriggerUseCase(call.longParameter("triggerId"))) throw IllegalArgumentException("Trigger not found.")
            "Trigger deleted."
        }
    }
}

/** The new-post form's fields, kept to fill the form again after a refusal. */
private class NewPostForm {
    var title = ""
    var caption = ""
    var hashtags = ""
    var scheduledAt = ""
    var aiGenerated = false
    var trialReel = ""
    var shareToFeed = true
    val accountIds = mutableSetOf<Long>()
    val mediaIds = mutableListOf<Long>()

    fun read(name: String, value: String) {
        when (name) {
            "title" -> title = value
            "caption" -> caption = value
            "hashtags" -> hashtags = value
            "scheduledAt" -> scheduledAt = value
            "aiGenerated" -> aiGenerated = value == "on" || value == "true"
            "trialReel" -> trialReel = value
            "hideFromFeed" -> shareToFeed = !(value == "on" || value == "true")
            "accountIds" -> value.toLongOrNull()?.let { accountIds += it }
            "mediaIds" -> value.toLongOrNull()?.let { mediaIds += it }
        }
    }
}

internal fun MediaAsset.toView(format: WebFormat, checked: Boolean) = MediaView(
    id = id,
    fileName = fileName,
    kind = words(kind.name),
    details = listOfNotNull(
        durationSeconds?.let { format.seconds(it) },
        if (width != null && height != null) "${width}×$height" else null,
        format.bytes(sizeBytes),
    ).joinToString(" · "),
    created = format.time(createdAt),
    checked = checked,
)
