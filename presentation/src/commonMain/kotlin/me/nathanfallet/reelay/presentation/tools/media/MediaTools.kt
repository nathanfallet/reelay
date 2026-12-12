package me.nathanfallet.reelay.presentation.tools.media

import io.modelcontextprotocol.kotlin.sdk.server.Server
import me.nathanfallet.reelay.api.requests.media.ImportMediaRequest
import me.nathanfallet.reelay.api.responses.media.MediaListResponse
import me.nathanfallet.reelay.presentation.mappers.media.toMediaResponse
import me.nathanfallet.reelay.presentation.mappers.media.toUploadMediaResponse
import me.nathanfallet.reelay.presentation.routes.media.MediaRoutesDependencies
import me.nathanfallet.reelay.presentation.routes.media.import
import me.nathanfallet.reelay.presentation.tools.*

/** Registers the media MCP tools. Shares [MediaRoutesDependencies] with the HTTP routes. */
fun Server.mediaTools(dependencies: MediaRoutesDependencies) = with(dependencies) {
    tool(
        name = "upload_media",
        description = "Add a video or image to reelay's media library, to use in a post. Give exactly one source: " +
                "url (reelay downloads it), path (a file on the machine reelay runs on) or base64 (with fileName " +
                "and contentType; fine for images, prefer url or path for videos). Returns the media id, its " +
                "probed properties and any warnings (duration, size, format) per platform.",
        inputSchema = schema {
            stringProperty("url", "A public http(s) URL of the file.")
            stringProperty("path", "An absolute path on the reelay machine.")
            stringProperty("base64", "The file bytes, base64-encoded.")
            stringProperty("fileName", "File name, required with base64 (e.g. clip.mp4).")
            stringProperty("contentType", "MIME type, required with base64 (e.g. video/mp4, image/jpeg).")
        },
    ) { request ->
        toolJson(import(request.decode<ImportMediaRequest>()).toUploadMediaResponse())
    }
    tool(
        name = "list_media",
        description = "List the media library, newest first: id, file name, type, duration, size, dimensions.",
        inputSchema = schema {
            integerProperty("limit", "How many (default 50).")
            integerProperty("offset", "How many to skip (default 0).")
        },
    ) { request ->
        val media = listMediaUseCase(request.long("limit") ?: 50, request.long("offset") ?: 0)
        toolJson(MediaListResponse(media.map { it.toMediaResponse() }))
    }
    tool(
        name = "delete_media",
        description = "Delete a media from the library. Refused while a post still uses it.",
        inputSchema = schema(required = listOf("mediaId")) {
            integerProperty("mediaId", "The media id.")
        },
    ) { request ->
        val id = request.requireLong("mediaId")
        if (deleteMediaUseCase(id)) toolText("Media $id deleted.") else toolError("Media $id not found.")
    }
}
