package me.nathanfallet.reelay.presentation.routes.media

import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import me.nathanfallet.reelay.domain.services.MediaStorage
import me.nathanfallet.reelay.domain.usecases.media.OpenMediaLinkUseCase

/** What serving signed media links needs. */
data class MediaFileRoutesDependencies(
    val openMediaLinkUseCase: OpenMediaLinkUseCase,
    val mediaStorage: MediaStorage,
)

/**
 * Serves a media file behind a signed, expiring link: this is where Instagram downloads the videos it
 * publishes. Open without login (the signature is the authorization); anything wrong is a plain 404.
 */
fun Route.mediaFileRoutes(dependencies: MediaFileRoutesDependencies) = with(dependencies) {
    get("/media-files/{id}/{expires}/{signature}/{name}") {
        val id = call.parameters["id"]?.toLongOrNull()
        val expires = call.parameters["expires"]?.toLongOrNull()
        val signature = call.parameters["signature"].orEmpty()
        val asset = if (id != null && expires != null) openMediaLinkUseCase(id, expires, signature) else null
        if (asset == null) return@get call.respond(HttpStatusCode.NotFound)

        call.response.header(HttpHeaders.CacheControl, "private, max-age=3600")
        call.respond(object : OutgoingContent.WriteChannelContent() {
            override val contentType = ContentType.parse(asset.contentType)
            override val contentLength = asset.sizeBytes

            override suspend fun writeTo(channel: ByteWriteChannel) {
                var offset = 0L
                while (offset < asset.sizeBytes) {
                    val chunk = mediaStorage.read(asset.storageKey, offset, CHUNK_SIZE)
                    if (chunk.isEmpty()) break
                    channel.writeFully(chunk)
                    offset += chunk.size
                }
            }
        })
    }
}

private const val CHUNK_SIZE = 1024 * 1024
