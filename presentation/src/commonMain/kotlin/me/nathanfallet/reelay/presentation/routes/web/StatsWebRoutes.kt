package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.server.freemarker.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.json.*
import me.nathanfallet.reelay.domain.models.metrics.AccountOverview
import me.nathanfallet.reelay.domain.models.metrics.AgeComparison
import me.nathanfallet.reelay.domain.models.metrics.PostPerformance
import me.nathanfallet.reelay.domain.models.metrics.ViewsCurve
import me.nathanfallet.reelay.presentation.mappers.publications.percentOf
import me.nathanfallet.reelay.presentation.views.*
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * The stats page: each account at a glance (followers, its usual views at 24 h, its outliers, views
 * gained per day), then every live post against its account's median at the same age.
 */
fun Route.statsWebRoutes(dependencies: DashboardWebRoutesDependencies) = with(dependencies) {
    get("/stats") {
        val format = runtimeSettings.webFormat()
        val query = call.request.queryParameters
        val accountId = query["account"]?.toLongOrNull()
        val days = query["days"]?.toIntOrNull()?.takeIf { it >= 0 } ?: 30
        val trialOnly = query["trial"] == "1"
        val now = Clock.System.now()

        val overview = publications.getAccountsOverviewUseCase(14)
        val posts = publications.listPostPerformanceUseCase(
            accountId = accountId,
            since = if (days == 0) null else now - days.days,
            trialOnly = trialOnly,
            limit = 500,
        )

        fun href(account: Long? = accountId, period: Int = days, trial: Boolean = trialOnly) =
            "/stats?" + listOfNotNull(account?.let { "account=$it" }, "days=$period", "trial=1".takeIf { trial }).joinToString("&")

        call.respond(
            FreeMarkerContent(
                "stats.ftl",
                mapOf(
                    "view" to StatsView(
                        layout = LayoutView("Stats", "stats"),
                        accounts = overview.map { it.toCard(format) },
                        viewsChartJson = dailyChartJson(overview) { it.viewsGained },
                        followersChartJson = dailyChartJson(overview) { it.followers },
                        posts = posts.map { it.toRow(format) },
                        periods = listOf(7 to "7 days", 30 to "30 days", 90 to "90 days", 0 to "All").map { (d, label) ->
                            StatsFilterView(label, href(period = d), d == days)
                        },
                        accountFilters = listOf(StatsFilterView("All accounts", href(account = null), accountId == null)) +
                            overview.map { StatsFilterView("@${it.account.username}", href(account = it.account.id), it.account.id == accountId) },
                        trialFilter = StatsFilterView("Trial reels only", href(trial = !trialOnly), trialOnly),
                    )
                ),
            )
        )
    }
}

private fun AccountOverview.toCard(format: WebFormat) = AccountCardView(
    username = account.username,
    platform = account.platform.label,
    followers = format.number(followers),
    followersGained7d = followersGained7d?.let { signed(it, format) },
    medianViews24h = format.number(medianViews24h),
    outliers = "$postsOver3x30d of $postsMeasured30d",
    today = format.number(days.lastOrNull()?.viewsGained),
    yesterday = format.number(days.getOrNull(days.size - 2)?.viewsGained),
)

private fun signed(value: Long, format: WebFormat) = if (value >= 0) "+${format.number(value)}" else "−${format.number(-value)}"

/** "3.6×", or "—" when unknown. */
internal fun multiple(value: Double?): String = value?.let { "${(it * 10).roundToLong() / 10.0}×" } ?: "—"

/** A rate already in percent: "4.2 %". */
private fun rate(value: Double?): String = value?.let { "${(it * 10).roundToLong() / 10.0} %" } ?: "—"

private fun age(hours: Double?): String = when {
    hours == null -> "—"
    hours < 48 -> "${hours.roundToLong()} h"
    else -> "${(hours / 24).roundToLong()} d"
}

/** The pill of a multiple: an outlier (×3 and more) stands out, a flop (under half) too. */
private fun multipleClass(value: Double?): String = when {
    value == null -> ""
    value >= 3.0 -> "pill-ok"
    value < 0.5 -> "pill-bad"
    else -> ""
}

private fun PostPerformance.toRow(format: WebFormat): PostStatsRowView {
    val values = stats.latest?.values
    val h2 = at(2)
    val h24 = at(24)
    val d3 = at(72)
    fun AgeComparison?.sort() = this?.multiple ?: -1.0
    return PostStatsRowView(
        postId = stats.publication.postId,
        label = excerpt(stats.post?.caption.orEmpty(), 60),
        account = stats.account?.let { "@${it.username}" } ?: "—",
        published = format.time(stats.publication.publishedAt),
        publishedSort = stats.publication.publishedAt?.toEpochMilliseconds() ?: 0,
        age = age(ageHours),
        ageSort = ageHours ?: -1.0,
        views = format.number(values?.views),
        viewsSort = values?.views ?: -1,
        reach = format.number(values?.reach),
        reachSort = values?.reach ?: -1,
        h2 = multiple(h2?.multiple),
        h2Sort = h2.sort(),
        h24Views = format.number(h24?.views),
        h24ViewsSort = h24?.views ?: -1,
        h24Median = format.number(h24?.accountMedian),
        medianMultiple24h = multiple(h24?.multiple),
        medianMultiple24hSort = h24.sort(),
        medianMultiple24hClass = multipleClass(h24?.multiple),
        d3 = multiple(d3?.multiple),
        d3Sort = d3.sort(),
        likes = rate(percentOf(values?.likes, values?.views)),
        comments = rate(percentOf(values?.comments, values?.views)),
        shares = rate(percentOf(values?.shares, values?.views)),
        saves = rate(percentOf(values?.saves, values?.views)),
        skip = format.percent(values?.skipRate),
        averageWatch = format.seconds(values?.averageWatchTimeSeconds),
        dms = dmsSent,
        trial = if (trialReel) "Trial" else "Main",
    )
}

/** One line per account over its days, for the views-per-day and followers charts. */
private fun dailyChartJson(overview: List<AccountOverview>, value: (me.nathanfallet.reelay.domain.models.metrics.AccountDay) -> Long?): String? {
    val lines = overview.mapIndexedNotNull { index, account ->
        val points = account.days.mapNotNull { day ->
            value(day)?.let { day.date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() to it }
        }
        if (points.isEmpty()) return@mapIndexedNotNull null
        buildJsonObject {
            put("label", "@${account.account.username}")
            put("color", CHART_PALETTE[index % CHART_PALETTE.size])
            put("badge", points.last().second.toString())
            putJsonArray("points") { points.forEach { (t, v) -> addJsonObject { put("t", t); put("v", v) } } }
        }
    }
    if (lines.isEmpty()) return null
    return buildJsonObject {
        put("yInvert", false)
        put("series", JsonArray(lines))
    }.toString()
}

/** A post's views by age against its account's median curve (dashed). */
internal fun curveChartJson(curve: ViewsCurve?): String? {
    if (curve == null || curve.points.size < 2) return null
    fun series(label: String, color: String, points: List<Pair<Double, Long>>, dashed: Boolean) = buildJsonObject {
        put("label", label)
        put("color", color)
        if (dashed) put("dashed", true)
        put("badge", points.lastOrNull()?.second?.toString() ?: "")
        putJsonArray("points") { points.forEach { (t, v) -> addJsonObject { put("t", t); put("v", v) } } }
    }
    val lines = listOfNotNull(
        series("This post", CHART_PALETTE[0], curve.points.map { it.ageHours to it.views }, false),
        curve.accountMedian.takeIf { it.isNotEmpty() }?.let { median ->
            series("Account median (${curve.medianOf} posts)", CHART_PALETTE[1], median.map { it.ageHours to it.views }, true)
        },
    )
    return buildJsonObject {
        put("yInvert", false)
        put("xUnit", "hours")
        put("series", JsonArray(lines))
    }.toString()
}
