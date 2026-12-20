package me.nathanfallet.reelay.domain.usecases.metrics

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.models.comments.DeliveryStatus
import me.nathanfallet.reelay.domain.models.metrics.MetricValues
import me.nathanfallet.reelay.domain.models.posts.PostOptions
import me.nathanfallet.reelay.domain.models.posts.PostPayload
import me.nathanfallet.reelay.domain.models.posts.TrialReelStrategy
import me.nathanfallet.reelay.domain.models.publications.Publication
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import me.nathanfallet.reelay.domain.testing.TestClock
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class PerformanceAnalyticsTest {

    private val f = PublishingFixture(clock = TestClock(Instant.parse("2026-12-10T00:00:00Z")))
    private val overview: GetAccountsOverviewUseCase = f.performance
    private val posts: ListPostPerformanceUseCase = f.performance
    private val curve: GetViewsCurveUseCase = f.performance

    /** A live post published at [at], with readings as (hours after publication, views). */
    private suspend fun post(account: Account, at: Instant, vararg readings: Pair<Number, Long>, trial: Boolean = false): Publication {
        val post = f.posts.create(PostPayload(caption = "x", mediaIds = emptyList(),
            options = PostOptions(trialReel = if (trial) TrialReelStrategy.MANUAL else null)))
        val created = f.publications.create(post.id, account.id, account.platform, PublicationMethod.API_DIRECT, PublicationState.PUBLISHED, at)
        val publication = f.publications.update(created.copy(publishedAt = at, remoteId = "m-${created.id}"))
        readings.forEach { (hours, views) ->
            val capturedAt = at + (hours.toDouble() * 3600).toLong().let { kotlin.time.Duration.parse("${it}s") }
            f.snapshots.create(publication.id, capturedAt, (capturedAt - at).inWholeMinutes, null, MetricValues(views = views))
        }
        return publication
    }

    @Test
    fun `a post is compared at equal age with its account's previous posts`() = runTest {
        val account = f.accounts.add()
        val start = Instant.parse("2026-12-01T00:00:00Z")
        listOf(1000L, 2000L, 3000L, 4000L).forEachIndexed { i, views ->
            post(account, start + (i * 12).hours, 2 to views / 10, 24 to views, 72 to views * 2)
        }
        val hit = post(account, start + 3.days, 2 to 900, 24 to 9000)
        // Imported long after: its first reading is a month old, so its early ages are unknown.
        val imported = post(account, start - 40.days, 960 to 50_000)

        val rows = posts(account.id).associateBy { it.stats.publication.id }

        val at24 = rows.getValue(hit.id).at(24)!!
        assertEquals(9000, at24.views)
        assertEquals(2500, at24.accountMedian, "median of the 4 previous posts at 24 h")
        assertEquals(3.6, at24.multiple!!, 0.001)
        assertNull(rows.getValue(hit.id).at(72)!!.views, "no reading around 3 days")
        assertNull(rows.getValue(imported.id).at(24)!!.views)
        assertNull(rows.getValue(imported.id).at(24)!!.accountMedian, "nothing before it")
        assertEquals(hit.id, rows.values.first().stats.publication.id, "newest first")
    }

    @Test
    fun `the posts table filters trial reels and counts the DMs sent`() = runTest {
        val account = f.accounts.add()
        val trial = post(account, f.clock.now - 2.days, 24 to 100, trial = true)
        post(account, f.clock.now - 1.days, 24 to 100)
        val delivery = f.triggers.reserveDelivery(1, trial.postId, trial.id, 1, "u1", "ana", false, f.clock.now)!!
        f.triggers.updateDelivery(delivery.id, DeliveryStatus.SENT, null, null, null, f.clock.now)

        val onlyTrials = posts(account.id, trialOnly = true)

        assertEquals(listOf(trial.id), onlyTrials.map { it.stats.publication.id })
        assertEquals(1, onlyTrials.single().dmsSent)
        assertEquals(48.0, onlyTrials.single().ageHours)
        assertEquals(1, posts(since = f.clock.now - 30.hours).size)
    }

    @Test
    fun `views gained and followers per UTC day`() = runTest {
        val account = f.accounts.add()
        // Live at midnight: 1200 views at noon, 2400 the next noon.
        post(account, Instant.parse("2026-12-08T00:00:00Z"), 12 to 1200, 36 to 2400)
        f.accountSnapshots.create(account.id, Instant.parse("2026-12-08T00:00:00Z"), AccountStats(followers = 1000))
        f.accountSnapshots.create(account.id, Instant.parse("2026-12-09T00:00:00Z"), AccountStats(followers = 1100))
        f.accountSnapshots.create(account.id, Instant.parse("2026-12-09T18:00:00Z"), AccountStats(followers = 1130))

        val days = overview(days = 4).single().days.associateBy { it.date }

        val dec8 = days.getValue(LocalDate(2026, 12, 8))
        assertEquals(1800, dec8.viewsGained, "1200 at noon, half of the next 1200 by midnight")
        assertEquals(100, dec8.followersGained)
        val dec9 = days.getValue(LocalDate(2026, 12, 9))
        assertEquals(600, dec9.viewsGained)
        assertEquals(1130, dec9.followers, "the latest reading, 6 hours old")
        assertEquals(0, days.getValue(LocalDate(2026, 12, 10)).viewsGained, "today, so far")
        assertNull(days.getValue(LocalDate(2026, 12, 7)).followersGained, "the day starts before the first reading")
    }

    @Test
    fun `an account's usual views, outliers and followers`() = runTest {
        val account = f.accounts.add()
        listOf(100L, 200L, 300L, 400L, 5000L).forEachIndexed { i, views ->
            post(account, f.clock.now - (10 - i).days, 24 to views)
        }
        f.accountSnapshots.create(account.id, f.clock.now - 8.days, AccountStats(followers = 900))
        f.accountSnapshots.create(account.id, f.clock.now - 1.hours, AccountStats(followers = 1000))

        val row = overview(days = 7).single()

        assertEquals(300, row.medianViews24h)
        assertEquals(5, row.postsMeasured30d)
        assertEquals(1, row.postsOver3x30d, "5000 against a median of 250")
        assertEquals(1000, row.followers)
        assertEquals(87, row.followersGained7d, "interpolated a week ago")
        assertEquals(7, row.days.size)
    }

    @Test
    fun `a post's curve against its account's median at the same ages`() = runTest {
        val account = f.accounts.add()
        val start = f.clock.now - 9.days
        repeat(3) { i -> post(account, start + i.days, 2 to 100L * (i + 1), 24 to 1000L * (i + 1)) }
        val latest = post(account, f.clock.now - 2.days, 2 to 500, 24 to 6000)

        val result = curve(latest.id)!!

        assertEquals(listOf(0.0, 2.0, 24.0), result.points.map { it.ageHours })
        assertEquals(6000, result.points.last().views)
        assertEquals(2000, result.accountMedian.first { it.ageHours == 24.0 }.views)
        assertEquals(200, result.accountMedian.first { it.ageHours == 2.0 }.views)
        assertEquals(3, result.medianOf)
        assertNull(curve(999))
    }

}
