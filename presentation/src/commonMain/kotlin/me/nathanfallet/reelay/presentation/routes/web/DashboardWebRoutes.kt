package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.http.*
import io.ktor.server.freemarker.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.alerts.Alert
import me.nathanfallet.reelay.domain.models.comments.CommentDetail
import me.nathanfallet.reelay.domain.models.comments.CommentReplyState
import me.nathanfallet.reelay.domain.models.metrics.MetricSnapshot
import me.nathanfallet.reelay.domain.models.metrics.PublicationStats
import me.nathanfallet.reelay.domain.models.metrics.RetentionCurve
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.presentation.routes.accounts.AccountsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.alerts.AlertsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.comments.CommentsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.media.MediaRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.posts.PostsRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.publications.PublicationsRoutesDependencies
import me.nathanfallet.reelay.presentation.views.*
import kotlin.math.roundToInt

/** Everything the dashboard pages read and do: the same bundles as the REST routes and MCP tools. */
data class DashboardWebRoutesDependencies(
    val accounts: AccountsRoutesDependencies,
    val media: MediaRoutesDependencies,
    val posts: PostsRoutesDependencies,
    val publications: PublicationsRoutesDependencies,
    val comments: CommentsRoutesDependencies,
    val alerts: AlertsRoutesDependencies,
    val runtimeSettings: RuntimeSettings,
)

/** Every publication state, to look publications up by id. */
internal val ALL_STATES = PublicationState.entries.toSet()

/** The overview and the alerts page. Posts, accounts and comments have their own files. */
fun Route.dashboardWebRoutes(dependencies: DashboardWebRoutesDependencies) = with(dependencies) {
    get("/") {
        val format = runtimeSettings.webFormat()
        val accountList = accounts.listAccountsUseCase()
        val byId = accountList.associateBy { it.id }
        val upcoming = publications.listPublicationStatsUseCase(
            setOf(PublicationState.SCHEDULED, PublicationState.QUEUED, PublicationState.PUBLISHING), limit = 10,
        )
        val top = publications.topPublicationsUseCase(days = 7, limit = 5)
        val openAlerts = alerts.listAlertsUseCase(limit = 50)
        val unanswered = comments.listCommentsUseCase(states = setOf(CommentReplyState.UNANSWERED), limit = 200)
        val postIds = publicationPostIds()
        call.respond(
            FreeMarkerContent(
                "overview.ftl",
                mapOf(
                    "view" to OverviewView(
                        layout = LayoutView("Overview", "overview"),
                        stats = listOf(
                            StatCardView(
                                "Accounts", accountList.count { it.status == AccountStatus.CONNECTED }.toString(),
                                accountList.count { it.status == AccountStatus.NEEDS_REAUTH }.let { if (it > 0) "$it to reconnect" else "connected" },
                                "/accounts",
                            ),
                            StatCardView("Upcoming", upcoming.size.let { if (it >= 10) "10+" else it.toString() }, "scheduled publications", "/posts"),
                            StatCardView("Unanswered", unanswered.size.let { if (it >= 200) "200+" else it.toString() }, "comments", "/comments"),
                            StatCardView("Alerts", openAlerts.size.toString(), "open", "/alerts"),
                        ),
                        upcoming = upcoming.map { it.toRow(format) },
                        top = top.map { it.toRow(format) },
                        alerts = openAlerts.take(5).map { it.toView(format, byId, postIds) },
                        comments = unanswered.take(5).map { it.toView(format, byId, postIds, emptyMap()) },
                        hasAccounts = accountList.isNotEmpty(),
                    )
                ),
            )
        )
    }

    get("/alerts") {
        val format = runtimeSettings.webFormat()
        val showAll = call.request.queryParameters["all"] != null
        val byId = accounts.listAccountsUseCase().associateBy { it.id }
        val postIds = publicationPostIds()
        call.respond(
            FreeMarkerContent(
                "alerts.ftl",
                mapOf(
                    "view" to AlertsView(
                        layout = LayoutView("Alerts", "alerts"),
                        alerts = alerts.listAlertsUseCase(includeAcknowledged = showAll, limit = 200).map { it.toView(format, byId, postIds) },
                        showAll = showAll,
                        notice = call.notice(),
                    )
                ),
            )
        )
    }
    post("/alerts/{id}/acknowledge") {
        webAction("/alerts") {
            alerts.acknowledgeAlertUseCase(call.longParameter("id")) ?: throw IllegalArgumentException("Alert not found.")
            "Alert acknowledged."
        }
    }
}

/** Publication id → post id, to link comments and alerts to their post. */
internal suspend fun DashboardWebRoutesDependencies.publicationPostIds(): Map<Long, Long> =
    publications.listPublicationStatsUseCase(ALL_STATES, limit = 1000).associate { it.publication.id to it.publication.postId }

/** The notice carried by the `ok` / `error` query parameters after an action. */
internal fun RoutingCall.notice(): NoticeView? {
    request.queryParameters["error"]?.let { return NoticeView(it, ok = false) }
    request.queryParameters["ok"]?.let { return NoticeView(it, ok = true) }
    return null
}

internal fun RoutingCall.longParameter(name: String): Long =
    parameters[name]?.toLongOrNull() ?: throw IllegalArgumentException("Invalid $name.")

/**
 * Runs a dashboard form action, then goes back to [back] with its message as a notice. A refusal
 * (validation, cadence, platform) comes back as an error notice instead of an error page.
 */
internal suspend fun RoutingContext.webAction(back: String, action: suspend () -> String) {
    val separator = if ('?' in back) "&" else "?"
    val target = try {
        "$back${separator}ok=${action().encodeURLParameter()}"
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalArgumentException) {
        "$back${separator}error=${e.message.orEmpty().encodeURLParameter()}"
    } catch (e: IllegalStateException) {
        "$back${separator}error=${e.message.orEmpty().encodeURLParameter()}"
    } catch (e: PlatformException) {
        "$back${separator}error=${e.message.orEmpty().encodeURLParameter()}"
    }
    call.respondRedirect(target)
}

internal fun PublicationStats.toRow(format: WebFormat): PublicationRowView {
    val values = latest?.values
    val time = publication.publishedAt ?: publication.scheduledAt
    return PublicationRowView(
        id = publication.id,
        postId = publication.postId,
        postLabel = post?.let { excerpt(it.title ?: it.caption) } ?: "Post ${publication.postId}",
        account = account?.let { "@${it.username}" } ?: "account ${publication.accountId}",
        platform = publication.platform.label,
        method = words(publication.method.name),
        state = words(publication.state.name),
        stateClass = stateClass(publication.state.name),
        time = format.time(time),
        timeSort = time.toEpochMilliseconds(),
        url = publication.remoteUrl,
        error = publication.error,
        views = format.number(values?.views),
        viewsSort = values?.views ?: -1,
        reach = format.number(values?.reach),
        likes = format.number(values?.likes),
        comments = format.number(values?.comments),
        shares = format.number(values?.shares),
        saves = format.number(values?.saves),
        checkpoint = latest?.checkpoint ?: "—",
        canRetry = publication.state == PublicationState.FAILED,
    )
}

internal fun Publication.toRow(format: WebFormat, account: Account?, postLabel: String, latest: MetricSnapshot?) =
    PublicationStats(this, null, account, latest).toRow(format).copy(postLabel = postLabel)

internal fun Alert.toView(format: WebFormat, accounts: Map<Long, Account>, postIds: Map<Long, Long>) = AlertView(
    id = id,
    kind = words(kind.name),
    kindClass = if (kind.name.startsWith("LOW") || kind.name.startsWith("BELOW")) "pill-warn" else "pill-bad",
    message = message,
    account = accounts[accountId]?.let { "@${it.username} · ${it.platform.label}" } ?: "account $accountId",
    time = format.time(createdAt),
    acknowledged = acknowledgedAt != null,
    postId = publicationId?.let { postIds[it] },
)

internal fun CommentDetail.toView(
    format: WebFormat,
    accounts: Map<Long, Account>,
    postIds: Map<Long, Long>,
    postLabels: Map<Long, String>,
): CommentView {
    val postId = postIds[comment.publicationId]
    return CommentView(
        id = comment.id,
        author = comment.authorUsername?.let { "@$it" } ?: "someone",
        text = comment.text,
        time = format.time(comment.postedAt),
        state = words(comment.replyState.name),
        stateClass = stateClass(comment.replyState.name),
        account = accounts[comment.accountId]?.let { "@${it.username} · ${it.platform.label}" } ?: "",
        postId = postId,
        postLabel = postId?.let { postLabels[it] ?: "Post $it" } ?: "",
        replies = replies.map {
            ReplyView(
                kind = if (it.kind.name == "PUBLIC") "public reply" else "private message",
                text = it.text,
                status = words(it.status.name),
                statusClass = stateClass(it.status.name),
                error = it.error,
                time = format.time(it.createdAt),
            )
        },
        canReply = comment.replyState != CommentReplyState.OWN,
        ignored = comment.replyState == CommentReplyState.IGNORED,
    )
}

/** The retention chart of a post: the latest curve of each publication that has one (YouTube). */
internal fun retentionChartJson(curves: List<Pair<String, RetentionCurve>>): String? {
    if (curves.isEmpty()) return null
    val lines = curves.mapIndexed { index, (label, curve) ->
        buildJsonObject {
            put("label", label)
            put("color", CHART_PALETTE[index % CHART_PALETTE.size])
            put("badge", "${(curve.points.last().percent * 10).roundToInt() / 10.0} % at the end")
            putJsonArray("points") {
                curve.points.forEach { p ->
                    addJsonObject {
                        put("t", (p.seconds * 10).roundToInt() / 10.0)
                        put("v", (p.percent * 10).roundToInt() / 10.0)
                    }
                }
            }
        }
    }
    return buildJsonObject {
        put("yInvert", false)
        put("xUnit", "seconds")
        put("vSuffix", " %")
        put("series", JsonArray(lines))
    }.toString()
}

internal val CHART_PALETTE = listOf("#7c5cff", "#ff5c8a", "#2bb673", "#f5a524", "#3b82f6", "#14b8a6")

/** The growth chart of a post: views over time, one line per publication. */
internal fun growthChartJson(series: List<Pair<String, List<MetricSnapshot>>>): String? {
    val palette = CHART_PALETTE
    val lines = series.mapIndexedNotNull { index, (label, snapshots) ->
        val points = snapshots.mapNotNull { s -> s.values.views?.let { s.capturedAt.toEpochMilliseconds() to it } }
        if (points.isEmpty()) return@mapIndexedNotNull null
        buildJsonObject {
            put("label", label)
            put("color", palette[index % palette.size])
            put("badge", points.last().second.toString())
            putJsonArray("points") {
                points.forEach { (t, v) -> addJsonObject { put("t", t); put("v", v) } }
            }
        }
    }
    if (lines.isEmpty()) return null
    return buildJsonObject {
        put("yInvert", false)
        put("series", JsonArray(lines))
    }.toString()
}
