package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.http.*
import io.ktor.server.freemarker.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import me.nathanfallet.reelay.domain.models.watch.GroupProfile
import me.nathanfallet.reelay.domain.models.watch.WatchedAccountSummary
import me.nathanfallet.reelay.domain.models.watch.WatchedVideoStats
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.presentation.mappers.watch.medianBreak
import me.nathanfallet.reelay.presentation.routes.watch.WatchRoutesDependencies
import me.nathanfallet.reelay.presentation.views.*
import kotlin.math.roundToLong

data class WatchWebRoutesDependencies(
    val watch: WatchRoutesDependencies,
    val runtimeSettings: RuntimeSettings,
)

/**
 * The account watch page: the accounts followed for study (read once a day through Instagram Business
 * Discovery), the posts at several times their account's median, the flops, and what each group shares.
 */
fun Route.watchWebRoutes(dependencies: WatchWebRoutesDependencies) = with(dependencies) {
    get("/watch") {
        val format = runtimeSettings.webFormat()
        val query = call.request.queryParameters
        val minMultiple = query["min"]?.toDoubleOrNull()?.takeIf { it >= 1.0 } ?: 3.0
        val days = query["days"]?.toIntOrNull()?.takeIf { it > 0 } ?: 30
        val niche = query["niche"]?.trim()?.ifBlank { null }

        val accounts = watch.listWatchedAccountsUseCase()
        val report = watch.findOutliersUseCase(minMultiple, days, niche, null, 100)

        fun href(min: Double = minMultiple, period: Int = days, label: String? = niche) =
            "/watch?" + listOfNotNull("min=${min.clean()}", "days=$period", label?.let { "niche=${it.encodeURLParameter()}" }).joinToString("&")

        call.respond(
            FreeMarkerContent(
                "watch.ftl",
                mapOf(
                    "view" to WatchView(
                        layout = LayoutView("Watch", "watch"),
                        notice = call.notice(),
                        accounts = accounts.map { it.toRow(format) },
                        outliers = report.outliers.map { it.toRow(format) },
                        flops = report.flops.map { it.toRow(format) },
                        winners = report.winners.toView(format),
                        losers = report.losers.toView(format),
                        multiples = listOf(3.0, 5.0, 10.0).map { StatsFilterView("×${it.clean()}", href(min = it), it == minMultiple) },
                        periods = listOf(7, 30, 90).map { StatsFilterView("$it days", href(period = it), it == days) },
                        niches = listOf(StatsFilterView("All niches", href(label = null), niche == null)) +
                            accounts.mapNotNull { it.account.niche }.distinct().sorted()
                                .map { StatsFilterView(it, href(label = it), it.equals(niche, ignoreCase = true)) },
                        minMultiple = minMultiple.clean(),
                    )
                ),
            )
        )
    }
    post("/watch/follow") {
        val params = call.receiveParameters()
        webAction("/watch") {
            val username = params["username"]?.trim().orEmpty()
            require(username.isNotEmpty()) { "Give a username." }
            val detail = watch.followAccountUseCase(username, params["niche"])
            "Following @${detail.summary.account.username}: ${detail.summary.videosTracked} posts read."
        }
    }
    post("/watch/{id}/read") {
        webAction("/watch") {
            val detail = watch.readWatchedAccountUseCase(call.longParameter("id"))
                ?: throw IllegalArgumentException("Watched account not found.")
            detail.summary.account.lastError?.let { throw IllegalStateException("@${detail.summary.account.username}: $it") }
            "@${detail.summary.account.username} read."
        }
    }
    post("/watch/{id}/unfollow") {
        webAction("/watch") {
            if (!watch.unfollowAccountUseCase(call.longParameter("id"))) throw IllegalArgumentException("Watched account not found.")
            "Account unfollowed, its readings deleted."
        }
    }
}

private fun Double.clean(): String = if (this % 1.0 == 0.0) toLong().toString() else toString()

private fun WatchedAccountSummary.toRow(format: WebFormat) = WatchAccountRowView(
    id = account.id,
    username = account.username,
    name = account.name,
    niche = account.niche ?: "—",
    followers = format.number(followers),
    followersSort = followers ?: -1,
    followersGained7d = followersGained7d?.let { if (it >= 0) "+${format.number(it)}" else "−${format.number(-it)}" } ?: "—",
    videos = videosTracked,
    medianViews = format.number(medianViews),
    medianViewsSort = medianViews ?: -1,
    previousMedianViews = format.number(previousMedianViews),
    medianShift = multiple(medianShift),
    medianShiftClass = if (!medianBreak()) "" else if ((medianShift ?: 1.0) >= 2.0) "pill-ok" else "pill-bad",
    outliers = outliers30d,
    flops = flops30d,
    lastRead = format.time(account.lastReadAt),
    error = account.lastError,
)

private fun WatchedVideoStats.toRow(format: WebFormat) = WatchVideoRowView(
    username = "@$username",
    niche = niche ?: "—",
    link = video.permalink,
    label = excerpt(video.caption.ifBlank { "(no caption)" }, 60),
    type = video.mediaType?.lowercase()?.replace('_', ' ') ?: "—",
    published = format.time(video.publishedAt),
    publishedSort = video.publishedAt.toEpochMilliseconds(),
    age = ageHours?.let { if (it < 48) "${it.roundToLong()} h" else "${(it / 24).roundToLong()} d" } ?: "—",
    ageSort = ageHours ?: -1.0,
    views = format.number(views),
    viewsSort = views ?: -1,
    comparedAt = comparedAtHours?.let { if (it < 48) "$it h" else "${it / 24} d" } ?: "—",
    accountMedian = format.number(accountMedian),
    medianMultiple = multiple(medianMultiple),
    medianMultipleSort = medianMultiple ?: -1.0,
    medianMultipleClass = medianMultiple.let { m ->
        when {
            m == null -> ""
            m >= 3.0 -> "pill-ok"
            m < 0.5 -> "pill-bad"
            else -> ""
        }
    },
    likeRate = percent(likeRate),
    commentRate = percent(commentRate),
)

private fun percent(value: Double?): String = value?.let { "${(it * 10).roundToLong() / 10.0} %" } ?: "—"

private fun GroupProfile.toView(format: WebFormat) = WatchProfileView(
    count = count,
    medianViews = format.number(medianViews),
    medianMultiple = multiple(medianMultiple),
    medianCaptionLength = medianCaptionLength?.let { "$it characters" } ?: "—",
    medianLikeRate = percent(medianLikeRate),
    medianCommentRate = percent(medianCommentRate),
    hoursUtc = hoursUtc.take(3).joinToString(", ") { "${it}h" }.ifEmpty { "—" },
    mediaTypes = mediaTypes.entries.sortedByDescending { it.value }
        .joinToString(", ") { "${it.key.lowercase().replace('_', ' ')} ${it.value}" }.ifEmpty { "—" },
)
