package me.nathanfallet.reelay.domain.usecases.publications

import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.platforms.Capability
import me.nathanfallet.reelay.domain.models.platforms.Platform
import me.nathanfallet.reelay.domain.models.platforms.PlatformException
import me.nathanfallet.reelay.domain.models.publications.PublicationMethod
import me.nathanfallet.reelay.domain.models.publications.PublicationState
import me.nathanfallet.reelay.domain.services.platforms.RemotePublication
import me.nathanfallet.reelay.domain.testing.FakePlatformAdapter
import me.nathanfallet.reelay.domain.testing.PublishingFixture
import kotlin.test.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ImportPublishedUseCaseTest {

    private val fixture = PublishingFixture()
    private val now = fixture.clock.now

    private fun remote(id: String, age: kotlin.time.Duration, caption: String = "Post $id") =
        RemotePublication(id, "https://example.com/$id", now - age, caption)

    @Test
    fun `the first import reads the whole history and measures every post`() = runTest {
        val account = fixture.accounts.add()
        fixture.adapter().published = { listOf(remote("new", 2.days), remote("old", 400.days, "An old reel #tbt")) }

        val result = fixture.importPublished(account.id)

        assertEquals(ImportResult(2), result)
        assertEquals(listOf<kotlin.time.Instant?>(null), fixture.adapter().listedAfter, "no lower bound: the whole history")
        val imported = fixture.publications.publications.values.sortedBy { it.publishedAt }
        assertEquals(listOf("old", "new"), imported.map { it.remoteId })
        imported.forEach {
            assertEquals(PublicationMethod.IMPORTED, it.method)
            assertEquals(PublicationState.PUBLISHED, it.state)
            assertEquals(account.id, it.accountId)
        }
        val (old, new) = imported
        assertEquals("https://example.com/old", old.remoteUrl)
        assertEquals(now - 400.days, old.publishedAt)
        // First readings are spread, oldest first; comments are only polled on recent posts.
        assertEquals(now, old.nextSnapshotAt)
        assertEquals(now + 10.seconds, new.nextSnapshotAt)
        assertNull(old.nextCommentsPollAt)
        assertEquals(now + 10.seconds, new.nextCommentsPollAt)
        val oldPost = fixture.posts.posts.getValue(old.postId)
        assertEquals("An old reel #tbt", oldPost.caption)
        assertEquals(emptyList(), oldPost.mediaIds)
        assertEquals(now - 400.days, oldPost.createdAt, "an imported post is dated at its publication")
        assertEquals(now, fixture.accounts.lastImports[account.id])
        assertEquals(now + 6.hours, fixture.accounts.nextImports[account.id])
    }

    @Test
    fun `the next imports only add what is new`() = runTest {
        val account = fixture.accounts.add()
        val ours = fixture.livePublication(account) // published by reelay itself
        fixture.adapter().published = { listOf(remote("a", 3.days)) }
        fixture.importPublished(account.id)

        fixture.clock.advance(6.hours)
        fixture.adapter().published = { listOf(remote("b", 1.hours), remote("a", 3.days), remote(ours.remoteId!!, 6.hours)) }
        val result = fixture.importPublished(account.id)

        assertEquals(ImportResult(1), result)
        assertEquals(now - 7.days, fixture.adapter().listedAfter.last(), "the last import, with a week of overlap")
        assertEquals(setOf(ours.remoteId, "a", "b"), fixture.publications.publications.values.map { it.remoteId }.toSet())
        assertEquals(3, fixture.publications.publications.size)
    }

    @Test
    fun `a rate limit postpones the import to when the platform allows it`() = runTest {
        val account = fixture.accounts.add()
        fixture.adapter().published = { throw PlatformException.RateLimited("Slow down", 20.minutes) }

        val result = fixture.importPublished(account.id)

        assertEquals(0, result.imported)
        assertEquals("Slow down", result.error)
        assertEquals(now + 20.minutes, fixture.accounts.nextImports[account.id])
        assertNull(fixture.accounts.lastImports[account.id])
        assertEquals("Slow down", fixture.accounts.importErrors[account.id], "the reason stays on the account")
    }

    @Test
    fun `an unexpected failure is kept on the account and the job retried, a success clears it`() = runTest {
        val account = fixture.accounts.add()
        fixture.adapter().published = { throw IllegalStateException("Incorrect string value") }

        assertFailsWith<IllegalStateException> { fixture.importPublished(account.id) }
        assertEquals("Incorrect string value", fixture.accounts.importErrors[account.id])

        fixture.adapter().published = { listOf(remote("a", 2.days)) }
        assertEquals(1, fixture.importPublished(account.id).imported)
        assertNull(fixture.accounts.importErrors[account.id])
    }

    @Test
    fun `due imports are queued once, never-imported accounts first of all`() = runTest {
        val noImport = FakePlatformAdapter(Platform.TIKTOK, capabilities = setOf(Capability.METRICS))
        val fixture = PublishingFixture(adapters = listOf(FakePlatformAdapter(), noImport))
        val fresh = fixture.accounts.add()
        val recent = fixture.accounts.add()
        fixture.accounts.markImported(recent.id, now, now + 6.hours)
        fixture.accounts.add(platform = Platform.TIKTOK)

        assertEquals(1, fixture.dispatchImports())
        assertEquals(listOf(fresh.id), fixture.jobs.imports)
        assertEquals(now + 1.hours, fixture.accounts.nextImports[fresh.id], "leased while the job runs")
        assertEquals(0, fixture.dispatchImports())

        assertTrue(fixture.queueImport(recent.id))
        assertEquals(listOf(fresh.id, recent.id), fixture.jobs.imports)
        assertFalse(fixture.queueImport(999))
    }

}
