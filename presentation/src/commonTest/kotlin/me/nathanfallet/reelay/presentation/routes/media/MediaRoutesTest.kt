package me.nathanfallet.reelay.presentation.routes.media

import io.ktor.client.plugins.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.toList
import me.nathanfallet.reelay.api.requests.media.ImportMediaRequest
import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.services.ImportedMedia
import me.nathanfallet.reelay.domain.usecases.media.*
import me.nathanfallet.reelay.presentation.routes.Fixtures
import me.nathanfallet.reelay.presentation.routes.routesUnderTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MediaRoutesTest {

    private val listMedia = mockk<ListMediaUseCase>()
    private val getMedia = mockk<GetMediaUseCase>()
    private val upload = mockk<UploadMediaUseCase>()
    private val import = mockk<ImportMediaUseCase>()
    private val deleteMedia = mockk<DeleteMediaUseCase>()

    private val asset = MediaAsset(5, MediaKind.IMAGE, "cover.jpg", "image/jpeg", 4, "abc", null, 1080, 1920, "ab/abc.jpg", Fixtures.now)

    private fun ApplicationTestBuilder.client() = routesUnderTest {
        mediaRoutes(MediaRoutesDependencies(listMedia, getMedia, upload, import, deleteMedia))
    }

    @Test
    fun `uploads a file as a stream`() = testApplication {
        val received = slot<ImportedMedia>()
        var bytes = byteArrayOf()
        coEvery { upload(capture(received)) } coAnswers {
            bytes = received.captured.chunks.toList().fold(byteArrayOf()) { acc, chunk -> acc + chunk }
            UploadedMedia(asset, duplicate = false)
        }

        val uploaded = client().media.upload("cover.jpg", "image/jpeg", byteArrayOf(1, 2, 3, 4))
        assertEquals(5, uploaded.media.id)
        assertEquals("cover.jpg", received.captured.fileName)
        assertEquals("image/jpeg", received.captured.contentType)
        assertContentEquals(byteArrayOf(1, 2, 3, 4), bytes)
    }

    @Test
    fun `imports from a URL`() = testApplication {
        coEvery { import.fromUrl("https://example.com/clip.mp4") } returns UploadedMedia(asset, duplicate = true)

        assertEquals(true, client().media.import(ImportMediaRequest(url = "https://example.com/clip.mp4")).duplicate)
    }

    @Test
    fun `an import needs exactly one source`() = testApplication {
        val error = assertFailsWith<ClientRequestException> {
            client().media.import(ImportMediaRequest(url = "https://example.com/a.mp4", path = "/tmp/a.mp4"))
        }
        assertEquals(HttpStatusCode.BadRequest, error.response.status)
    }
}
