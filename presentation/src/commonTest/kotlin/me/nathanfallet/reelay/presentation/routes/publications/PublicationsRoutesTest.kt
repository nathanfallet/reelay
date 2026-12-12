package me.nathanfallet.reelay.presentation.routes.publications

import io.ktor.client.plugins.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.mockk
import me.nathanfallet.reelay.domain.models.metrics.MethodSummary
import me.nathanfallet.reelay.domain.models.metrics.PublicationStats
import me.nathanfallet.reelay.domain.models.metrics.StatsComparison
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.usecases.metrics.*
import me.nathanfallet.reelay.domain.usecases.publications.RetryPublicationUseCase
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.routesUnderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes

class PublicationsRoutesTest {

    private val listStats = mockk<ListPublicationStatsUseCase>()
    private val getMetrics = mockk<GetPublicationMetricsUseCase>()
    private val capture = mockk<CaptureSnapshotUseCase>()
    private val retry = mockk<RetryPublicationUseCase>()
    private val top = mockk<TopPublicationsUseCase>()
    private val compare = mockk<ComparePublicationsUseCase>()

    private val stats = PublicationStats(Fixtures.publication, Fixtures.post, Fixtures.account, Fixtures.snapshot)

    private fun ApplicationTestBuilder.client() = routesUnderTest {
        publicationsRoutes(PublicationsRoutesDependencies(listStats, getMetrics, capture, retry, top, compare))
    }

    @Test
    fun `lists live publications by default, missing metrics stay null`() = testApplication {
        coEvery { listStats(setOf(PublicationState.PUBLISHED), null, null, 50) } returns listOf(stats)

        val row = client().publications.getAll().publications.single()
        assertEquals(120, row.latest?.values?.views)
        assertNull(row.latest?.values?.shares)
    }

    @Test
    fun `filters by states and platform`() = testApplication {
        coEvery { listStats(setOf(PublicationState.SCHEDULED, PublicationState.QUEUED), 1, Platform.INSTAGRAM, 10) } returns emptyList()

        assertEquals(0, client().publications.getAll(listOf("scheduled", "QUEUED"), 1, "instagram", 10).publications.size)
    }

    @Test
    fun `an unknown platform is a 400`() = testApplication {
        val error = assertFailsWith<ClientRequestException> { client().publications.getAll(platform = "myspace") }
        assertEquals(HttpStatusCode.BadRequest, error.response.status)
    }

    @Test
    fun `refreshing a publication that is not live is a 404`() = testApplication {
        coEvery { capture(20, false) } returns null

        val error = assertFailsWith<ClientRequestException> { client().publications.refreshMetrics(20) }
        assertEquals(HttpStatusCode.NotFound, error.response.status)
    }

    @Test
    fun `a platform rate limit is a 429`() = testApplication {
        coEvery { capture(20, false) } throws PlatformException.RateLimited("Too many calls.", 10.minutes)

        val error = assertFailsWith<ClientRequestException> { client().publications.refreshMetrics(20) }
        assertEquals(HttpStatusCode.TooManyRequests, error.response.status)
    }

    @Test
    fun `compares the given publications by method`() = testApplication {
        coEvery { compare(listOf(20, 21), null, null, 24, 30) } returns StatsComparison(
            24, listOf(stats.copy(atAge = Fixtures.snapshot)), listOf(MethodSummary(PublicationMethod.API_DIRECT, 1, 120.0, 100.0)),
        )

        val comparison = client().publications.compare(listOf(20, 21))
        assertEquals(24, comparison.ageHours)
        assertEquals("API_DIRECT", comparison.byMethod.single().method)
    }
}
