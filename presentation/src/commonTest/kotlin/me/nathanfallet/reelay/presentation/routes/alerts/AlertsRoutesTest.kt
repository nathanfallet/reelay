package me.nathanfallet.reelay.presentation.routes.alerts

import io.ktor.client.plugins.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.mockk
import me.nathanfallet.reelay.domain.usecases.alerts.AcknowledgeAlertUseCase
import me.nathanfallet.reelay.domain.usecases.alerts.ListAlertsUseCase
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.routesUnderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

class AlertsRoutesTest {

    private val listAlerts = mockk<ListAlertsUseCase>()
    private val acknowledge = mockk<AcknowledgeAlertUseCase>()

    private fun ApplicationTestBuilder.client() = routesUnderTest {
        alertsRoutes(AlertsRoutesDependencies(listAlerts, acknowledge))
    }

    @Test
    fun `lists the open alerts`() = testApplication {
        coEvery { listAlerts(null, false, 50) } returns listOf(Fixtures.alert)

        assertEquals(listOf("LOW_VIEWS_EARLY"), client().alerts.getAll().alerts.map { it.kind })
    }

    @Test
    fun `acknowledges an alert`() = testApplication {
        coEvery { acknowledge(50) } returns Fixtures.alert.copy(acknowledgedAt = Fixtures.now)

        assertNotNull(client().alerts.acknowledge(50).acknowledgedAt)
    }

    @Test
    fun `an unknown alert is a 404`() = testApplication {
        coEvery { acknowledge(51) } returns null

        val error = assertFailsWith<ClientRequestException> { client().alerts.acknowledge(51) }
        assertEquals(HttpStatusCode.NotFound, error.response.status)
    }
}
