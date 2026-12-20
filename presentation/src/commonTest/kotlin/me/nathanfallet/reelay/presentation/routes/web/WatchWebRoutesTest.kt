package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.mockk
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.watch.*
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.watch.*
import me.nathanfallet.reelay.presentation.config.configureTemplating
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.watch.WatchRoutesDependencies
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days

class WatchWebRoutesTest {

    private val follow = mockk<FollowAccountUseCase>()
    private val list = mockk<ListWatchedAccountsUseCase>()
    private val outliers = mockk<FindOutliersUseCase>()
    private val settings = mockk<SettingsRepository>().also { repository ->
        coEvery { repository.get(any()) } returns null
    }

    private val account = WatchedAccount(7, Platform.INSTAGRAM, "creator.one", "fitness", "Creator One", Fixtures.now, Fixtures.now, null, "rate limited")
    private val post = WatchedVideo(3, 7, "m1", "AbC1", "https://www.instagram.com/reel/AbC1/", "VIDEO", "Hit of the week", Fixtures.now - 3.days, Fixtures.now)
    private val stats = WatchedVideoStats(post, "creator.one", "fitness", 5_000, 250, 12, Fixtures.now, 72.0, 72, 5_000, 1_000, 5.0, 5.0, 0.24)
    private val profile = GroupProfile(1, 5_000, 5.0, 15, 5.0, 0.24, listOf(18, 9), mapOf("VIDEO" to 1))

    private fun ApplicationTestBuilder.serve() {
        val watch = WatchRoutesDependencies(follow, mockk(), list, mockk(), mockk(), outliers, mockk())
        application {
            configureTemplating()
            routing { watchWebRoutes(WatchWebRoutesDependencies(watch, RuntimeSettings(settings))) }
        }
    }

    @Test
    fun `the watch page shows the accounts, the posts to look at and what the winners share`() = testApplication {
        coEvery { list() } returns listOf(WatchedAccountSummary(account, 52_000, -20, 40, 1_000, 2_400, 0.42, 2, 1))
        coEvery { outliers(5.0, 7, "fitness", null, 100) } returns
            OutlierReport(listOf(stats), emptyList(), 5.0, profile, profile.copy(count = 0, hoursUtc = emptyList(), mediaTypes = emptyMap()))
        serve()

        val response = client.get("/watch?min=5&days=7&niche=fitness")
        assertEquals(HttpStatusCode.OK, response.status)
        val page = response.bodyAsText()
        assertContains(page, "@creator.one")
        assertContains(page, "rate limited")
        assertContains(page, "pill-bad", message = "the median halved: a break")
        assertContains(page, "Hit of the week")
        assertContains(page, "5.0×")
        assertContains(page, "18h, 9h")
    }

    @Test
    fun `the page renders empty, and a refused follow comes back as a notice`() = testApplication {
        coEvery { list() } returns emptyList()
        coEvery { outliers(any(), any(), any(), any(), any()) } returns
            OutlierReport(emptyList(), emptyList(), 3.0, GroupProfile(0, null, null, null, null, null, emptyList(), emptyMap()),
                GroupProfile(0, null, null, null, null, null, emptyList(), emptyMap()))
        coEvery { follow("private.person", "") } throws PlatformException.Rejected("@private.person cannot be read.")
        serve()

        assertEquals(HttpStatusCode.OK, client.get("/watch").status)
        val redirect = createClient { followRedirects = false }
            .submitForm("/watch/follow", parameters { append("username", "private.person"); append("niche", "") })
        assertEquals(HttpStatusCode.Found, redirect.status)
        assertContains(redirect.headers[HttpHeaders.Location]!!, "error=")
    }
}
