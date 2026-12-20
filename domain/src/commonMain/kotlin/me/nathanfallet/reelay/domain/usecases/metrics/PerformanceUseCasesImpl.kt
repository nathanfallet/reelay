package me.nathanfallet.reelay.domain.usecases.metrics

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.toLocalDateTime
import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.metrics.*
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.repositories.AccountSnapshotsRepository
import me.nathanfallet.reelay.domain.repositories.AccountsRepository
import me.nathanfallet.reelay.domain.repositories.CommentTriggersRepository
import me.nathanfallet.reelay.domain.repositories.MetricSnapshotsRepository
import me.nathanfallet.reelay.domain.repositories.PublicationsRepository
import me.nathanfallet.reelay.domain.services.ThrottleDetector
import me.nathanfallet.reelay.domain.services.ViewsTimeline
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The numbers behind the dashboard, all from the stored readings: views at equal ages, the account's
 * rolling median (its 10 previous posts measured at that age), views gained per UTC day, followers.
 */
class PerformanceAnalytics(
    private val publicationsRepository: PublicationsRepository,
    private val metricSnapshotsRepository: MetricSnapshotsRepository,
    private val accountsRepository: AccountsRepository,
    private val accountSnapshotsRepository: AccountSnapshotsRepository,
    private val commentTriggersRepository: CommentTriggersRepository,
    private val assembler: PublicationStatsAssembler,
    private val clock: Clock = Clock.System,
) : GetAccountsOverviewUseCase, ListPostPerformanceUseCase, GetViewsCurveUseCase {

    /** An account's live publications, oldest first, each with its views timeline. */
    private class Tracked(val publication: Publication, val publishedAt: Instant, val timeline: ViewsTimeline)

    private suspend fun tracked(accountId: Long?): List<Tracked> {
        val publications = publicationsRepository.listPublished(accountId, null, MAX_PUBLICATIONS, 0)
            .filter { it.publishedAt != null }
        val history = metricSnapshotsRepository.listByPublications(publications.map { it.id })
        return publications
            .map { Tracked(it, it.publishedAt!!, ViewsTimeline.of(it.publishedAt, history[it.id].orEmpty())) }
            .sortedBy { it.publishedAt }
    }

    /** The median at [ageHours] of the [MEDIAN_OF] latest posts of the account published before [before]. */
    private fun medianBefore(account: List<Tracked>, before: Instant, ageHours: Int): Pair<Long?, Int> {
        val values = account.asSequence()
            .filter { it.publishedAt < before }
            .sortedByDescending { it.publishedAt }
            .mapNotNull { it.timeline.viewsAtAge(ageHours.hours) }
            .take(MEDIAN_OF)
            .toList()
        if (values.size < MIN_FOR_MEDIAN) return null to values.size
        return ThrottleDetector.median(values).roundToLong() to values.size
    }

    private fun compare(post: Tracked, account: List<Tracked>): List<AgeComparison> =
        ViewsTimeline.COMPARED_AGES_HOURS.map { age ->
            val views = post.timeline.viewsAtAge(age.hours)
            val median = medianBefore(account, post.publishedAt, age).first
            AgeComparison(age, views, median, if (views != null && median != null && median > 0) views.toDouble() / median else null)
        }

    // ---- Posts table ----

    override suspend fun invoke(accountId: Long?, since: Instant?, until: Instant?, trialOnly: Boolean, limit: Int): List<PostPerformance> {
        val all = tracked(accountId)
        val byAccount = all.groupBy { it.publication.accountId }
        val shown = all
            .filter { (since == null || it.publishedAt >= since) && (until == null || it.publishedAt < until) }
            .sortedByDescending { it.publishedAt }
        val stats = assembler.assemble(shown.map { it.publication }).associateBy { it.publication.id }
        val dms = commentTriggersRepository.countSentByPublications(shown.map { it.publication.id })
        val now = clock.now()
        return shown.asSequence()
            .map { post ->
                val row = stats.getValue(post.publication.id)
                PostPerformance(
                    stats = row,
                    ageHours = (now - post.publishedAt).inWholeMinutes / 60.0,
                    byAge = compare(post, byAccount[post.publication.accountId].orEmpty()),
                    dmsSent = dms[post.publication.id] ?: 0,
                    trialReel = row.post?.options?.trialReel != null,
                )
            }
            .filter { !trialOnly || it.trialReel }
            .take(limit.coerceIn(1, MAX_PUBLICATIONS))
            .toList()
    }

    // ---- One post's curve ----

    override suspend fun invoke(publicationId: Long): ViewsCurve? {
        val publication = publicationsRepository.get(publicationId) ?: return null
        val account = tracked(publication.accountId)
        val post = account.firstOrNull { it.publication.id == publicationId }
        val stats = assembler.assemble(listOf(publication)).single()
        if (post == null) return ViewsCurve(stats, emptyList(), emptyList(), 0)
        var medianOf = 0
        val median = ViewsTimeline.CURVE_AGES.mapNotNull { age ->
            val (value, count) = medianBefore(account, post.publishedAt, age.inWholeHours.toInt())
            medianOf = maxOf(medianOf, count)
            value?.let { CurvePoint(age.inWholeHours.toDouble(), it) }
        }
        val points = post.timeline.byAge().map { (age, views) -> CurvePoint(age, views) }
        return ViewsCurve(stats, points, median, medianOf)
    }

    // ---- Accounts ----

    override suspend fun invoke(days: Int): List<AccountOverview> {
        val now = clock.now()
        val today = now.toLocalDateTime(TimeZone.UTC).date
        val dates = (days.coerceIn(1, 90) - 1 downTo 0).map { today.minus(DatePeriod(days = it)) }
        val accounts = accountsRepository.list().filter { it.status != AccountStatus.DISABLED }
        val all = tracked(null).groupBy { it.publication.accountId }
        return accounts.map { account ->
            val posts = all[account.id].orEmpty()
            val followers = accountSnapshotsRepository.listByAccount(account.id, now - (days + 8).days)
            val latest = accountSnapshotsRepository.latestByAccounts(listOf(account.id))[account.id]
            val dayRows = dates.map { date -> day(date, posts, followers, now) }
            val measured = posts.filter { now - it.publishedAt <= 30.days }
                .mapNotNull { post -> compare(post, posts).first { it.ageHours == 24 }.takeIf { it.views != null } }
            AccountOverview(
                account = account,
                followers = latest?.stats?.followers,
                followersCapturedAt = latest?.capturedAt,
                followersGained7d = followersAt(followers, now, now)?.let { end ->
                    followersAt(followers, now - 7.days, now)?.let { start -> end - start }
                },
                medianViews24h = posts.sortedByDescending { it.publishedAt }
                    .mapNotNull { it.timeline.viewsAtAge(24.hours) }.take(MEDIAN_OF)
                    .takeIf { it.size >= MIN_FOR_MEDIAN }?.let { ThrottleDetector.median(it).roundToLong() },
                postsMeasured30d = measured.size,
                postsOver3x30d = measured.count { (it.multiple ?: 0.0) >= 3.0 },
                days = dayRows,
            )
        }
    }

    private fun day(date: LocalDate, posts: List<Tracked>, followers: List<AccountSnapshot>, now: Instant): AccountDay {
        val start = date.atStartOfDayIn(TimeZone.UTC)
        val end = minOf(date.plus(DatePeriod(days = 1)).atStartOfDayIn(TimeZone.UTC), now)
        val gained = posts.sumOf { it.timeline.viewsAt(end) - it.timeline.viewsAt(start) }
        val followersEnd = followersAt(followers, end, now)
        val followersStart = followersAt(followers, start, now)
        return AccountDay(
            date = date,
            viewsGained = gained.roundToLong(),
            followers = followersEnd,
            followersGained = if (followersEnd != null && followersStart != null) followersEnd - followersStart else null,
        )
    }

    /**
     * Followers at [t], interpolated between the two readings around it; after the last reading, that
     * reading if it is recent (the next one is due within hours). Null before the first reading.
     */
    private fun followersAt(snapshots: List<AccountSnapshot>, t: Instant, now: Instant): Long? {
        val points = snapshots.mapNotNull { s -> s.stats.followers?.let { s.capturedAt to it } }
        val before = points.lastOrNull { it.first <= t } ?: return null
        val after = points.firstOrNull { it.first >= t }
            ?: return before.second.takeIf { t - before.first <= FOLLOWERS_FRESHNESS || now - before.first <= FOLLOWERS_FRESHNESS }
        if (after.first == before.first) return before.second
        val f = (t - before.first).inWholeMilliseconds.toDouble() / (after.first - before.first).inWholeMilliseconds
        return (before.second + (after.second - before.second) * f).roundToLong()
    }

    companion object {
        /** The account's usual: the median of this many previous posts measured at the same age. */
        const val MEDIAN_OF = 10
        const val MIN_FOR_MEDIAN = 3
        const val MAX_PUBLICATIONS = 2000
        val FOLLOWERS_FRESHNESS = 12.hours
    }

}
