package me.nathanfallet.reelay.domain.usecases.watch

import me.nathanfallet.reelay.domain.models.watch.*
import me.nathanfallet.reelay.domain.repositories.WatchedAccountsRepository
import me.nathanfallet.reelay.domain.repositories.WatchedVideosRepository
import me.nathanfallet.reelay.domain.services.ThrottleDetector
import me.nathanfallet.reelay.domain.services.ViewsTimeline
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The numbers of the account watch, from the stored daily readings. A post is always compared at equal
 * age: its views at its age at the latest reading (capped at a week, when views have settled) against
 * the median of its account's 10 previous posts at that same age. Never a verdict before 24 hours.
 *
 * Posts already old when the account was followed have a first reading weeks after they went live; for
 * ages past a week, that first later reading stands for their settled views.
 */
class AccountWatchAnalytics(
    private val watchedAccountsRepository: WatchedAccountsRepository,
    private val watchedVideosRepository: WatchedVideosRepository,
    private val clock: Clock = Clock.System,
) : ListWatchedAccountsUseCase, GetWatchedAccountUseCase, FindOutliersUseCase, GetWatchedVideoUseCase {

    private class Tracked(val video: WatchedVideo, val readings: List<WatchedVideoReading>) {
        val timeline = ViewsTimeline(video.publishedAt, readings.map { it.capturedAt to it.views })
        val latest = readings.lastOrNull()
    }

    /** Each account's posts, oldest first, with their readings. */
    private suspend fun load(accountIds: Collection<Long>): Map<Long, List<Tracked>> {
        val videos = watchedVideosRepository.listByAccounts(accountIds)
        val readings = watchedVideosRepository.listReadings(videos.map { it.id })
        return videos.map { Tracked(it, readings[it.id].orEmpty()) }
            .sortedBy { it.video.publishedAt }
            .groupBy { it.video.watchedAccountId }
    }

    private fun Tracked.viewsAt(hours: Int): Long? =
        timeline.viewsAtAge(hours.hours) ?: if (hours >= MATURE_HOURS) timeline.firstViewsFrom(hours.hours) else null

    private fun medianBefore(siblings: List<Tracked>, before: Instant, hours: Int): Long? {
        val values = siblings.asSequence()
            .filter { it.video.publishedAt < before }
            .sortedByDescending { it.video.publishedAt }
            .mapNotNull { it.viewsAt(hours) }
            .take(MEDIAN_OF)
            .toList()
        return values.takeIf { it.size >= MIN_FOR_MEDIAN }?.let { ThrottleDetector.median(it).roundToLong() }
    }

    private fun stats(post: Tracked, account: WatchedAccount, siblings: List<Tracked>): WatchedVideoStats {
        val latest = post.latest
        val ageHours = latest?.let { (it.capturedAt - post.video.publishedAt).inWholeMinutes / 60.0 }
        val comparedAt = ageHours?.let { minOf(floor(it).toInt(), MATURE_HOURS) }?.takeIf { it >= 1 && latest.views != null }
        val comparedViews = comparedAt?.let { post.viewsAt(it) }
        val median = comparedAt?.let { medianBefore(siblings, post.video.publishedAt, it) }
        return WatchedVideoStats(
            video = post.video,
            username = account.username,
            niche = account.niche,
            views = latest?.views,
            likes = latest?.likes,
            comments = latest?.comments,
            capturedAt = latest?.capturedAt,
            ageHours = ageHours,
            comparedAtHours = comparedAt,
            comparedViews = comparedViews,
            accountMedian = median,
            medianMultiple = if (comparedViews != null && median != null && median > 0) comparedViews.toDouble() / median else null,
            likeRate = percent(latest?.likes, latest?.views),
            commentRate = percent(latest?.comments, latest?.views),
        )
    }

    /** Whether the post is old enough to be judged. */
    private fun WatchedVideoStats.judged() = medianMultiple != null && (comparedAtHours ?: 0) >= MIN_VERDICT_HOURS

    private fun summary(
        account: WatchedAccount,
        posts: List<Tracked>,
        readings: List<WatchedAccountReading>,
        now: Instant,
    ): Pair<WatchedAccountSummary, List<WatchedVideoStats>> {
        val stats = posts.map { stats(it, account, posts) }
        val mature = posts.sortedByDescending { it.video.publishedAt }
            .filter { it.latest != null && it.latest.capturedAt - it.video.publishedAt >= MATURE_HOURS.hours }
            .mapNotNull { it.viewsAt(MATURE_HOURS) }
        val median = mature.take(MEDIAN_OF).takeIf { it.size >= MIN_FOR_MEDIAN }?.let { ThrottleDetector.median(it).roundToLong() }
        val previous = mature.drop(MEDIAN_OF).take(MEDIAN_OF).takeIf { it.size >= MIN_FOR_MEDIAN }
            ?.let { ThrottleDetector.median(it).roundToLong() }
        val recent = stats.filter { now - it.video.publishedAt <= 30.days && it.judged() }
        val latestFollowers = readings.lastOrNull { it.followers != null }
        val weekAgo = readings.lastOrNull { it.followers != null && it.capturedAt <= now - 7.days + 12.hours }
        val summary = WatchedAccountSummary(
            account = account,
            followers = latestFollowers?.followers,
            followersGained7d = if (latestFollowers != null && weekAgo != null) latestFollowers.followers!! - weekAgo.followers!! else null,
            videosTracked = posts.size,
            medianViews = median,
            previousMedianViews = previous,
            medianShift = if (median != null && previous != null && previous > 0) median.toDouble() / previous else null,
            outliers30d = recent.count { it.medianMultiple!! >= OUTLIER },
            flops30d = recent.count { it.medianMultiple!! < FLOP },
        )
        return summary to stats
    }

    // ---- Accounts ----

    override suspend fun invoke(): List<WatchedAccountSummary> {
        val now = clock.now()
        val accounts = watchedAccountsRepository.list()
        val posts = load(accounts.map { it.id })
        val readings = watchedAccountsRepository.listReadingsByAccounts(accounts.map { it.id }, now - 8.days)
        return accounts.map { summary(it, posts[it.id].orEmpty(), readings[it.id].orEmpty(), now).first }
    }

    override suspend fun invoke(watchedAccountId: Long, days: Int): WatchedAccountDetail? {
        val account = watchedAccountsRepository.get(watchedAccountId) ?: return null
        val now = clock.now()
        val readings = watchedAccountsRepository.listReadings(account.id, now - maxOf(days.coerceIn(1, 3650), 8).days)
        val (summary, stats) = summary(account, load(listOf(account.id))[account.id].orEmpty(), readings, now)
        return WatchedAccountDetail(
            summary = summary,
            readings = readings.filter { it.capturedAt >= now - days.coerceIn(1, 3650).days },
            videos = stats.sortedByDescending { it.video.publishedAt },
        )
    }

    // ---- Outliers ----

    override suspend fun invoke(minMultiple: Double, days: Int, niche: String?, watchedAccountId: Long?, limit: Int): OutlierReport {
        val now = clock.now()
        val accounts = watchedAccountsRepository.list().filter {
            (watchedAccountId == null || it.id == watchedAccountId) &&
                (niche == null || it.niche.equals(niche.trim(), ignoreCase = true))
        }
        val posts = load(accounts.map { it.id })
        val judged = accounts.flatMap { account ->
            val siblings = posts[account.id].orEmpty()
            siblings.filter { now - it.video.publishedAt <= days.coerceIn(1, 3650).days }
                .map { stats(it, account, siblings) }
                .filter { it.judged() }
        }
        val threshold = minMultiple.coerceAtLeast(1.0)
        val winners = judged.filter { it.medianMultiple!! >= threshold }.sortedByDescending { it.medianMultiple }
        val flops = judged.filter { it.medianMultiple!! < FLOP }.sortedBy { it.medianMultiple }
        val count = limit.coerceIn(1, 500)
        return OutlierReport(winners.take(count), flops.take(count), threshold, profile(winners), profile(flops))
    }

    private fun profile(posts: List<WatchedVideoStats>) = GroupProfile(
        count = posts.size,
        medianViews = posts.mapNotNull { it.views }.takeIf { it.isNotEmpty() }?.let { ThrottleDetector.median(it).roundToLong() },
        medianMultiple = medianOf(posts.mapNotNull { it.medianMultiple }),
        medianCaptionLength = posts.map { it.video.caption.length.toLong() }.takeIf { it.isNotEmpty() }
            ?.let { ThrottleDetector.median(it).roundToLong().toInt() },
        medianLikeRate = medianOf(posts.mapNotNull { it.likeRate }),
        medianCommentRate = medianOf(posts.mapNotNull { it.commentRate }),
        hoursUtc = posts.groupingBy { hourUtc(it.video.publishedAt) }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .map { it.key },
        mediaTypes = posts.groupingBy { it.video.mediaType ?: "UNKNOWN" }.eachCount(),
    )

    // ---- One post ----

    override suspend fun invoke(reference: String): WatchedVideoTimeline? {
        val trimmed = reference.trim()
        val video = WatchLinks.shortcode(trimmed)?.let { watchedVideosRepository.findByShortcode(it) }
            ?: watchedVideosRepository.findByShortcode(trimmed)
            ?: watchedVideosRepository.findByRemoteId(trimmed)
            ?: return null
        val account = watchedAccountsRepository.get(video.watchedAccountId) ?: return null
        val siblings = load(listOf(account.id))[account.id].orEmpty()
        val post = siblings.first { it.video.id == video.id }
        return WatchedVideoTimeline(stats(post, account, siblings), post.readings)
    }

    companion object {
        const val MEDIAN_OF = 10
        const val MIN_FOR_MEDIAN = 3
        /** A week: views have mostly settled, so older posts are compared there. */
        const val MATURE_HOURS = 168
        /** No verdict on a post younger than a day. */
        const val MIN_VERDICT_HOURS = 24
        const val OUTLIER = 3.0
        const val FLOP = 0.5

        private fun percent(part: Long?, whole: Long?): Double? =
            if (part == null || whole == null || whole <= 0) null else part * 100.0 / whole

        private fun medianOf(values: List<Double>): Double? {
            if (values.isEmpty()) return null
            val sorted = values.sorted()
            return if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
        }

        private fun hourUtc(instant: Instant): Int = ((instant.epochSeconds / 3600) % 24).toInt()
    }

}
