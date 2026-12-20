package me.nathanfallet.reelay.presentation.routes.watch

import io.ktor.client.plugins.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import me.nathanfallet.reelay.api.requests.watch.FollowAccountRequest
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.watch.*
import me.nathanfallet.reelay.domain.usecases.watch.*
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.routesUnderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class WatchRoutesTest {

    private val follow = mockk<FollowAccountUseCase>()
    private val unfollow = mockk<UnfollowAccountUseCase>()
    private val list = mockk<ListWatchedAccountsUseCase>()
    private val get = mockk<GetWatchedAccountUseCase>()
    private val read = mockk<ReadWatchedAccountUseCase>()
    private val outliers = mockk<FindOutliersUseCase>()
    private val video = mockk<GetWatchedVideoUseCase>()

    private val account = WatchedAccount(7, Platform.INSTAGRAM, "creator.one", "fitness", "Creator One", Fixtures.now, Fixtures.now, null, null)
    private val summary = WatchedAccountSummary(account, 52_000, 300, 40, 1_000, 400, 2.5, 2, 1)
    private val post = WatchedVideo(3, 7, "m1", "AbC1", "https://www.instagram.com/reel/AbC1/", "VIDEO", "Hit", Fixtures.now - 3.days, Fixtures.now - 2.days)
    private val stats = WatchedVideoStats(post, "creator.one", "fitness", 5_000, 250, 12, Fixtures.now, 72.0, 72, 5_000, 1_000, 5.0, 5.0, 0.24)
    private val detail = WatchedAccountDetail(summary, listOf(WatchedAccountReading(1, 7, Fixtures.now, 52_000, 120)), listOf(stats))
    private val profile = GroupProfile(1, 5_000, 5.0, 3, 5.0, 0.24, listOf(18), mapOf("VIDEO" to 1))

    private fun ApplicationTestBuilder.client() = routesUnderTest {
        watchRoutes(WatchRoutesDependencies(follow, unfollow, list, get, read, outliers, video))
    }

    @Test
    fun `following answers the account read at once, and a refusal says why`() = testApplication {
        coEvery { follow("@creator.one", "fitness") } returns detail
        coEvery { follow("private.person", null) } throws PlatformException.Rejected("@private.person cannot be read.")
        val client = client()

        val followed = client.watch.follow(FollowAccountRequest("@creator.one", "fitness"))
        assertEquals("creator.one", followed.account.username)
        assertTrue(followed.account.medianBreak, "the median more than doubled")
        assertEquals(5.0, followed.videos.single().medianMultiple)

        val error = assertFailsWith<ResponseException> { client.watch.follow(FollowAccountRequest("private.person")) }
        assertEquals(HttpStatusCode.BadGateway, error.response.status)
        assertTrue("@private.person cannot be read." in error.message!!)
    }

    @Test
    fun `lists, reads, unfollows`() = testApplication {
        coEvery { list() } returns listOf(summary)
        coEvery { read(7) } returns detail
        coEvery { get(7, 30) } returns detail
        coEvery { unfollow(7) } returns true
        coEvery { unfollow(8) } returns false
        val client = client()

        assertEquals(52_000, client.watch.getAll().accounts.single().followers)
        assertEquals(1, client.watch.read(7).readings.size)
        assertEquals("Hit", client.watch.get(7, 30).videos.single().caption)
        client.watch.unfollow(7)
        coVerify { unfollow(7) }
        val error = assertFailsWith<ClientRequestException> { client.watch.unfollow(8) }
        assertEquals(HttpStatusCode.NotFound, error.response.status)
    }

    @Test
    fun `outliers come with what the winners share, and an unknown post is a 404`() = testApplication {
        coEvery { outliers(5.0, 7, "fitness", null, 20) } returns OutlierReport(listOf(stats), emptyList(), 5.0, profile, profile.copy(count = 0))
        coEvery { video("https://www.instagram.com/reel/AbC1/") } returns WatchedVideoTimeline(stats, emptyList())
        coEvery { video("nope") } returns null
        val client = client()

        val report = client.watch.outliers(minMultiple = 5.0, days = 7, niche = "fitness", limit = 20)
        assertEquals("m1", report.outliers.single().remoteId)
        assertEquals(listOf(18), report.winners.hoursUtc)
        assertEquals(72, client.watch.video("https://www.instagram.com/reel/AbC1/").video.comparedAtHours)
        val error = assertFailsWith<ClientRequestException> { client.watch.video("nope") }
        assertEquals(HttpStatusCode.NotFound, error.response.status)
    }
}
