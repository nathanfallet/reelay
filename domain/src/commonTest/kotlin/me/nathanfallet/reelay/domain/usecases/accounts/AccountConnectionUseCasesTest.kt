package me.nathanfallet.reelay.domain.usecases.accounts

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.accounts.Account
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.accounts.AccountTokens
import me.nathanfallet.reelay.domain.models.accounts.ConnectedAccount
import me.nathanfallet.reelay.domain.models.accounts.OAuthState
import me.nathanfallet.reelay.domain.models.alerts.AlertKind
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.repositories.OAuthStatesRepository
import me.nathanfallet.reelay.domain.services.platforms.PlatformAdapters
import me.nathanfallet.reelay.domain.testing.*
import kotlin.test.*
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class FakeOAuthStatesRepository : OAuthStatesRepository {
    val states = mutableMapOf<String, OAuthState>()
    override suspend fun create(state: OAuthState) {
        states[state.state] = state
    }

    override suspend fun consume(state: String) = states.remove(state)
    override suspend fun deleteOlderThan(before: Instant) {
        states.values.removeAll { it.createdAt < before }
    }
}

class AccountConnectionUseCasesTest {

    private val clock = TestClock()
    private val accounts = FakeAccountsRepository(clock)
    private val alerts = FakeAlertsRepository()
    private val states = FakeOAuthStatesRepository()
    private var refresh: (AccountTokens) -> AccountTokens = { it.copy(accessToken = "renewed") }
    private val adapter = object : me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter by FakePlatformAdapter() {
        override suspend fun refreshTokens(account: Account, tokens: AccountTokens) = refresh(tokens)
        override fun nextTokenRefresh(tokens: AccountTokens, now: Instant) = now + 168.hours
    }
    private val adapters = PlatformAdapters(listOf(adapter))
    private val start = StartAccountConnectionUseCaseImpl(adapters, states, clock)
    private val complete = CompleteAccountConnectionUseCaseImpl(adapters, states, accounts, clock)
    private val refreshTokens = RefreshAccountTokensUseCaseImpl(accounts, alerts, adapters, clock)

    private fun stateOf(url: String) = url.substringAfter("state=")

    @Test
    fun `connecting twice updates the same account`() = runTest {
        val first = complete(Platform.INSTAGRAM, stateOf(start(Platform.INSTAGRAM, "https://r/cb")), "abc").single()
        accounts.updateStatus(first.id, AccountStatus.NEEDS_REAUTH, "expired")

        val again = complete(Platform.INSTAGRAM, stateOf(start(Platform.INSTAGRAM, "https://r/cb")), "abc").single()

        assertEquals(first.id, again.id)
        assertEquals(AccountStatus.CONNECTED, again.status)
        assertEquals(clock.now + 168.hours, again.nextTokenRefreshAt)
        assertEquals(1, accounts.accounts.size)
        assertEquals(clock.now, accounts.nextImports[again.id], "its posts are imported right away")
    }

    @Test
    fun `every account a login shares is connected`() = runTest {
        val shared = object : me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter by FakePlatformAdapter() {
            override suspend fun completeAuthorization(code: String, redirectUri: String, codeVerifier: String?) = listOf(
                ConnectedAccount("remote-a", "brand_a", null, null, AccountTokens("token")),
                ConnectedAccount("remote-b", "brand_b", null, null, AccountTokens("token")),
            )
        }
        val useCase = CompleteAccountConnectionUseCaseImpl(PlatformAdapters(listOf(shared)), states, accounts, clock)

        val connected = useCase(Platform.INSTAGRAM, stateOf(start(Platform.INSTAGRAM, "https://r/cb")), "abc")

        assertEquals(listOf("brand_a", "brand_b"), connected.map { it.username })
        assertEquals(2, accounts.accounts.size)
    }

    @Test
    fun `a state is single use, recent, and tied to its platform`() = runTest {
        val state = stateOf(start(Platform.INSTAGRAM, "https://r/cb"))
        complete(Platform.INSTAGRAM, state, "abc")
        assertFailsWith<InvalidOAuthStateException> { complete(Platform.INSTAGRAM, state, "abc") }

        val other = stateOf(start(Platform.INSTAGRAM, "https://r/cb"))
        assertFailsWith<InvalidOAuthStateException> { complete(Platform.TIKTOK, other, "abc") }

        val old = stateOf(start(Platform.INSTAGRAM, "https://r/cb"))
        clock.advance(61.minutes)
        assertFailsWith<InvalidOAuthStateException> { complete(Platform.INSTAGRAM, old, "abc") }
        assertFailsWith<InvalidOAuthStateException> { complete(Platform.INSTAGRAM, "forged", "abc") }
    }

    @Test
    fun `a platform without credentials cannot be connected`() = runTest {
        val unconfigured = object : me.nathanfallet.reelay.domain.services.platforms.PlatformAdapter by FakePlatformAdapter() {
            override suspend fun isConfigured() = false
        }
        val use = StartAccountConnectionUseCaseImpl(PlatformAdapters(listOf(unconfigured)), states, clock)

        val error = assertFailsWith<PlatformException.NotConfigured> { use(Platform.INSTAGRAM, "https://r/cb") }

        assertTrue(error.message!!.contains("Settings"))
    }

    @Test
    fun `refreshed tokens are stored with the next refresh time`() = runTest {
        val account = accounts.add()

        refreshTokens(account.id)

        assertEquals("renewed", accounts.tokens.getValue(account.id).accessToken)
        assertEquals(clock.now + 168.hours, accounts.accounts.getValue(account.id).nextTokenRefreshAt)
    }

    @Test
    fun `a refused refresh asks for a reconnection, once`() = runTest {
        val account = accounts.add()
        refresh = { throw PlatformException.AuthExpired("revoked") }

        refreshTokens(account.id)
        accounts.updateStatus(account.id, AccountStatus.CONNECTED, null)
        refreshTokens(account.id)

        assertEquals(AccountStatus.NEEDS_REAUTH, accounts.accounts.getValue(account.id).status)
        assertEquals(listOf(AlertKind.AUTH_EXPIRED), alerts.alerts.map { it.kind })
    }

    @Test
    fun `a temporary failure tries again an hour later`() = runTest {
        val account = accounts.add()
        refresh = { throw PlatformException.Transient("502") }

        refreshTokens(account.id)

        assertEquals(AccountStatus.CONNECTED, accounts.accounts.getValue(account.id).status)
        assertEquals(clock.now + 1.hours, accounts.accounts.getValue(account.id).nextTokenRefreshAt)
    }

}
