package me.nathanfallet.reelay.domain.usecases.accounts

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.accounts.AccountStats
import me.nathanfallet.reelay.domain.models.accounts.AccountStatus
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class AccountSnapshotsUseCasesTest {

    private val f = PublishingFixture()
    private val adapter = f.adapter()

    @Test
    fun `a connected account is read now, then every 6 hours`() = runTest {
        val account = f.accounts.add()
        f.accounts.add(status = AccountStatus.NEEDS_REAUTH)

        assertEquals(1, f.dispatchAccountSnapshots())
        assertEquals(listOf(account.id), f.jobs.accountSnapshots)
        assertEquals(0, f.dispatchAccountSnapshots(), "leased while the reading runs")

        adapter.accountStats = { AccountStats(followers = 1520, following = 12, mediaCount = 84) }
        val snapshot = f.captureAccountSnapshot(account.id)!!

        assertEquals(1520, snapshot.stats.followers)
        assertEquals(f.clock.now + 6.hours, f.accounts.accounts.getValue(account.id).nextStatsAt)
        f.clock.advance(6.hours)
        assertEquals(1, f.dispatchAccountSnapshots())
    }

    @Test
    fun `a refused reading is retried, and an expired login asks for a reconnection`() = runTest {
        val account = f.accounts.add()

        adapter.accountStats = { throw PlatformException.RateLimited("slow down", 20.minutes) }
        assertNull(f.captureAccountSnapshot(account.id))
        assertEquals(f.clock.now + 20.minutes, f.accounts.accounts.getValue(account.id).nextStatsAt)

        adapter.accountStats = { throw PlatformException.AuthExpired("expired") }
        assertNull(f.captureAccountSnapshot(account.id))
        assertEquals(AccountStatus.NEEDS_REAUTH, f.accounts.accounts.getValue(account.id).status)
        assertTrue(f.accountSnapshots.snapshots.isEmpty())
    }

    @Test
    fun `a platform without the capability is never queued`() = runTest {
        f.accounts.add(platform = Platform.TIKTOK)
        assertEquals(0, f.dispatchAccountSnapshots())
    }

    @Test
    fun `the history covers the days asked, oldest first`() = runTest {
        val account = f.accounts.add()
        f.accountSnapshots.create(account.id, f.clock.now - 40.days, AccountStats(followers = 900))
        f.accountSnapshots.create(account.id, f.clock.now - 1.days, AccountStats(followers = 1000))
        f.accountSnapshots.create(account.id, f.clock.now - 2.days, AccountStats(followers = 990))

        assertEquals(listOf(990L, 1000L), f.listAccountSnapshots(account.id, 30).map { it.stats.followers })
    }

}
