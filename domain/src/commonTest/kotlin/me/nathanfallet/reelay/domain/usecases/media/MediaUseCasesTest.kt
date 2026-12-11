package me.nathanfallet.reelay.domain.usecases.media

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import me.nathanfallet.reelay.domain.models.media.*
import me.nathanfallet.reelay.domain.repositories.MediaAssetsRepository
import me.nathanfallet.reelay.domain.repositories.PostsRepository
import me.nathanfallet.reelay.domain.services.ImportedMedia
import me.nathanfallet.reelay.domain.services.MediaStorage
import kotlin.test.*
import kotlin.time.Instant

class MediaUseCasesTest {

    private val storage = mockk<MediaStorage>(relaxUnitFun = true)
    private val assets = mockk<MediaAssetsRepository>()
    private val posts = mockk<PostsRepository>()
    private val upload = UploadMediaUseCaseImpl(storage, assets)

    private val existing = MediaAsset(
        7, MediaKind.VIDEO, "a.mp4", "video/mp4", 10, "abc", 12.0, 1080, 1920, "k/old", Instant.parse("2026-12-01T00:00:00Z"),
    )

    private fun imported(type: String = "video/mp4") = ImportedMedia("clip.mp4", type, flowOf(ByteArray(10)))

    @Test
    fun `the same file uploaded twice is stored once`() = runTest {
        coEvery { storage.write(any(), any()) } returns StoredFile("k/new", 10, "abc")
        coEvery { assets.getBySha256("abc") } returns existing

        val result = upload(imported())

        assertTrue(result.duplicate)
        assertEquals(7, result.asset.id)
        coVerify { storage.delete("k/new") }
        coVerify(exactly = 0) { assets.create(any()) }
    }

    @Test
    fun `a new video keeps what its header says`() = runTest {
        coEvery { storage.write(any(), any()) } returns StoredFile("k/new", 10, "def")
        coEvery { assets.getBySha256("def") } returns null
        coEvery { storage.probe("k/new", "video/mp4") } returns MediaProbeResult(MediaKind.VIDEO, 30.0, 1080, 1920)
        coEvery { assets.create(any()) } answers {
            val p = firstArg<MediaAssetPayload>()
            existing.copy(id = 8, sha256 = p.sha256, durationSeconds = p.durationSeconds, storageKey = p.storageKey)
        }

        val result = upload(imported())

        assertFalse(result.duplicate)
        assertEquals(30.0, result.asset.durationSeconds)
        assertEquals("k/new", result.asset.storageKey)
    }

    @Test
    fun `an unknown file type is refused and its copy removed`() = runTest {
        coEvery { storage.write(any(), any()) } returns StoredFile("k/new", 10, "ghi")
        coEvery { assets.getBySha256("ghi") } returns null
        coEvery { storage.probe(any(), any()) } returns MediaProbeResult(null, null, null, null)

        assertFailsWith<UnsupportedMediaException> { upload(imported("application/zip")) }
        coVerify { storage.delete("k/new") }
    }

    @Test
    fun `media used by a post cannot be deleted`() = runTest {
        coEvery { assets.get(7) } returns existing
        coEvery { posts.isMediaUsed(7) } returns true

        assertFailsWith<MediaInUseException> { DeleteMediaUseCaseImpl(assets, posts, storage)(7) }
        coVerify(exactly = 0) { storage.delete(any()) }
    }

    @Test
    fun `deleting unused media removes the record and the file`() = runTest {
        coEvery { assets.get(7) } returns existing
        coEvery { posts.isMediaUsed(7) } returns false
        coEvery { assets.delete(7) } returns true

        assertTrue(DeleteMediaUseCaseImpl(assets, posts, storage)(7))
        coVerify { storage.delete("k/old") }
    }

}
