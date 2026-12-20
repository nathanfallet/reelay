package me.nathanfallet.reelay.presentation.routes.accounts

import io.ktor.client.plugins.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import me.nathanfallet.reelay.api.requests.accounts.UpdateCadenceRequest
import me.nathanfallet.reelay.domain.models.accounts.AccountSnapshot
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.models.accounts.CadenceRule
import me.nathanfallet.reelay.domain.models.publications.CadenceVerdict
import me.nathanfallet.reelay.domain.usecases.accounts.*
import me.nathanfallet.reelay.domain.usecases.publications.CheckCadenceUseCase
import me.nathanfallet.reelay.domain.usecases.publications.QueueImportUseCase
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.routesUnderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.minutes

class AccountsRoutesTest {

    private val listPlatforms = mockk<ListPlatformsUseCase>()
    private val listAccounts = mockk<ListAccountsUseCase>()
    private val getAccount = mockk<GetAccountUseCase>()
    private val updateCadence = mockk<UpdateAccountCadenceUseCase>()
    private val deleteAccount = mockk<DeleteAccountUseCase>()
    private val checkCadence = mockk<CheckCadenceUseCase>()
    private val queueImport = mockk<QueueImportUseCase>()
    private val listSnapshots = mockk<ListAccountSnapshotsUseCase>()

    private fun ApplicationTestBuilder.client() = routesUnderTest {
        accountsRoutes(AccountsRoutesDependencies(listPlatforms, listAccounts, getAccount, updateCadence, deleteAccount, checkCadence, queueImport, listSnapshots))
    }

    @Test
    fun `lists the accounts`() = testApplication {
        coEvery { listAccounts() } returns listOf(Fixtures.account)

        val accounts = client().accounts.getAll().accounts
        assertEquals(listOf("creator"), accounts.map { it.username })
        assertEquals("instagram", accounts.single().platform)
    }

    @Test
    fun `an account's followers over time`() = testApplication {
        coEvery { getAccount(1) } returns Fixtures.account
        coEvery { getAccount(9) } returns null
        coEvery { listSnapshots(1, 30) } returns listOf(
            AccountSnapshot(1, 1, Fixtures.now, AccountStats(followers = 1000, mediaCount = 50)),
            AccountSnapshot(2, 1, Fixtures.now + 360.minutes, AccountStats(followers = 1012, mediaCount = 51)),
        )
        val client = client()

        val history = client.accounts.snapshots(1, 30)
        assertEquals(listOf(1000L, 1012L), history.snapshots.map { it.followers })
        val missing = assertFailsWith<ClientRequestException> { client.accounts.snapshots(9) }
        assertEquals(HttpStatusCode.NotFound, missing.response.status)
    }

    @Test
    fun `updates the cadence`() = testApplication {
        coEvery { updateCadence(1, 2, 120) } returns Fixtures.account.copy(maxPostsPerDay = 2, minGapMinutes = 120)

        val account = client().accounts.updateCadence(1, UpdateCadenceRequest(2, 120))
        assertEquals(2, account.maxPostsPerDay)
        assertEquals(120, account.minGapMinutes)
    }

    @Test
    fun `an invalid cadence is a 400 with the reason`() = testApplication {
        coEvery { updateCadence(1, 0, null) } throws IllegalArgumentException("At least one post per day.")

        val error = assertFailsWith<ClientRequestException> { client().accounts.updateCadence(1, UpdateCadenceRequest(0, null)) }
        assertEquals(HttpStatusCode.BadRequest, error.response.status)
    }

    @Test
    fun `an import is queued for a known account only`() = testApplication {
        coEvery { queueImport(1) } returns true
        coEvery { queueImport(9) } returns false

        val client = client()
        client.accounts.importPublished(1)
        coVerify { queueImport(1) }
        val error = assertFailsWith<ClientRequestException> { client.accounts.importPublished(9) }
        assertEquals(HttpStatusCode.NotFound, error.response.status)
    }

    @Test
    fun `an unknown account is a 404`() = testApplication {
        coEvery { getAccount(9) } returns null

        val error = assertFailsWith<ClientRequestException> { client().accounts.get(9) }
        assertEquals(HttpStatusCode.NotFound, error.response.status)
    }

    @Test
    fun `the cadence check explains a refusal`() = testApplication {
        val at = Fixtures.now
        coEvery { checkCadence(1, at) } returns CadenceVerdict(
            accountId = 1, username = "creator", at = at, rule = CadenceRule(4, 90), allowed = false,
            reasons = listOf("Only 30 minutes after the previous post (the minimum is 90)."), nextAllowedAt = at + 60.minutes,
        )

        val verdict = client().accounts.checkCadence(1, at)
        assertFalse(verdict.allowed)
        assertEquals(at + 60.minutes, verdict.nextAllowedAt)
        assertEquals(1, verdict.reasons.size)
    }
}
