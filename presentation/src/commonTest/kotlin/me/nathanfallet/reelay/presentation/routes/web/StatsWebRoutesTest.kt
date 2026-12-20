package me.nathanfallet.reelay.presentation.routes.web

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.routing.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.datetime.LocalDate
import me.nathanfallet.reelay.domain.models.metrics.AccountDay
import me.nathanfallet.reelay.domain.models.metrics.AccountOverview
import me.nathanfallet.reelay.domain.models.metrics.AgeComparison
import me.nathanfallet.reelay.domain.models.metrics.CurvePoint
import me.nathanfallet.reelay.domain.models.metrics.PostPerformance
import me.nathanfallet.reelay.domain.models.metrics.PublicationStats
import me.nathanfallet.reelay.domain.models.metrics.ViewsCurve
import me.nathanfallet.reelay.domain.repositories.SettingsRepository
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import me.nathanfallet.reelay.domain.usecases.metrics.GetAccountsOverviewUseCase
import me.nathanfallet.reelay.domain.usecases.metrics.ListPostPerformanceUseCase
import me.nathanfallet.reelay.presentation.config.configureTemplating
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.publications.PublicationsRoutesDependencies
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatsWebRoutesTest {

    private val overview = mockk<GetAccountsOverviewUseCase>()
    private val postPerformance = mockk<ListPostPerformanceUseCase>()
    private val settings = mockk<SettingsRepository>().also { repository ->
        coEvery { repository.get(any()) } returns null
    }

    private val stats = PublicationStats(Fixtures.publication, Fixtures.post, Fixtures.account, Fixtures.snapshot)

    private fun ApplicationTestBuilder.serve() {
        val publications = PublicationsRoutesDependencies(
            mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), mockk(), overview, postPerformance, mockk(),
        )
        val dependencies = DashboardWebRoutesDependencies(mockk(), mockk(), mockk(), publications, mockk(), mockk(), RuntimeSettings(settings))
        application {
            configureTemplating()
            routing { statsWebRoutes(dependencies) }
        }
    }

    @Test
    fun `the stats page shows each account and each post against its account's median`() = testApplication {
        val days = listOf(AccountDay(LocalDate(2026, 12, 18), 900, 800, null), AccountDay(LocalDate(2026, 12, 19), 1_500, 820, 20))
        coEvery { overview(14) } returns listOf(AccountOverview(Fixtures.account, 820, null, 40, 1_000, 8, 2, days))
        val byAge = listOf(AgeComparison(2, 300, 200, 1.5), AgeComparison(24, 3_600, 1_000, 3.6), AgeComparison(72, null, null, null))
        coEvery { postPerformance(any(), any(), any(), any(), any()) } returns listOf(PostPerformance(stats, 30.0, byAge, 4, true))
        serve()

        val response = client.get("/stats?days=7&trial=1")
        assertEquals(HttpStatusCode.OK, response.status)
        val page = response.bodyAsText()
        assertContains(page, "@${Fixtures.account.username}")
        assertContains(page, "3.6×")
        assertContains(page, "pill-ok")
        assertContains(page, "Trial")
    }

    @Test
    fun `the stats page renders with no account and no post`() = testApplication {
        coEvery { overview(14) } returns emptyList()
        coEvery { postPerformance(any(), any(), any(), any(), any()) } returns emptyList()
        serve()

        assertEquals(HttpStatusCode.OK, client.get("/stats").status)
    }

    @Test
    fun `the curve chart draws the post and the dashed median, and nothing with a single point`() {
        val points = listOf(CurvePoint(1.0, 100), CurvePoint(24.0, 2_000))
        val json = curveChartJson(ViewsCurve(stats, points, points, 10))!!
        assertContains(json, "\"xUnit\":\"hours\"")
        assertContains(json, "\"dashed\":true")
        assertContains(json, "Account median (10 posts)")
        assertNull(curveChartJson(ViewsCurve(stats, points.take(1), emptyList(), 0)))
    }
}
