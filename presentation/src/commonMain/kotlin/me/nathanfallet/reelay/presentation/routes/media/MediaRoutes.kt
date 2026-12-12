package me.nathanfallet.reelay.presentation.routes.media

import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.request.*
import io.ktor.server.resources.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import me.nathanfallet.reelay.api.requests.media.ImportMediaRequest
import me.nathanfallet.reelay.api.resources.media.MediaApi
import me.nathanfallet.reelay.api.responses.media.MediaListResponse
import me.nathanfallet.reelay.domain.services.ImportedMedia
import me.nathanfallet.reelay.domain.usecases.media.*
import me.nathanfallet.reelay.presentation.extensions.postAction
import me.nathanfallet.reelay.presentation.mappers.media.toMediaResponse
import me.nathanfallet.reelay.presentation.mappers.media.toUploadMediaResponse
import kotlin.io.encoding.Base64

/** Use cases the media surfaces need. Shared by the HTTP routes here, the MCP tools and the web upload. */
data class MediaRoutesDependencies(
    val listMediaUseCase: ListMediaUseCase,
    val getMediaUseCase: GetMediaUseCase,
    val uploadMediaUseCase: UploadMediaUseCase,
    val importMediaUseCase: ImportMediaUseCase,
    val deleteMediaUseCase: DeleteMediaUseCase,
)

/** The largest upload accepted: above every platform's own limit (Instagram: 300 MB). */
const val MAX_UPLOAD_BYTES = 1024L * 1024 * 1024

/** An import request, whichever of its sources is set. */
suspend fun MediaRoutesDependencies.import(request: ImportMediaRequest): UploadedMedia {
    val sources = listOfNotNull(request.url, request.path, request.base64)
    require(sources.size == 1) { "Give exactly one of url, path or base64." }
    request.url?.let { return importMediaUseCase.fromUrl(it) }
    request.path?.let { return importMediaUseCase.fromPath(it) }
    val bytes = Base64.decode(request.base64!!)
    val fileName = request.fileName ?: throw IllegalArgumentException("A fileName is required with base64.")
    val contentType = request.contentType ?: throw IllegalArgumentException("A contentType is required with base64.")
    return uploadMediaUseCase(ImportedMedia(fileName, contentType, flowOf(bytes)))
}

/** A multipart file part as a chunk stream: a 300 MB video is never held in memory. */
fun PartData.FileItem.chunks(): Flow<ByteArray> = flow {
    val channel = provider()
    val buffer = ByteArray(1024 * 1024)
    while (!channel.isClosedForRead) {
        val read = channel.readAvailable(buffer, 0, buffer.size)
        if (read > 0) emit(buffer.copyOf(read))
    }
}

/** Uploads every file part of a multipart request. */
suspend fun MediaRoutesDependencies.uploadParts(multipart: MultiPartData): List<UploadedMedia> {
    val uploaded = mutableListOf<UploadedMedia>()
    multipart.forEachPart { part ->
        try {
            if (part is PartData.FileItem && !part.originalFileName.isNullOrBlank()) {
                val contentType = part.contentType?.withoutParameters()?.toString() ?: "application/octet-stream"
                uploaded += uploadMediaUseCase(ImportedMedia(part.originalFileName!!, contentType, part.chunks()))
            }
        } finally {
            part.dispose()
        }
    }
    return uploaded
}

fun Route.mediaRoutes(dependencies: MediaRoutesDependencies) = with(dependencies) {
    get<MediaApi> { params ->
        call.respond(MediaListResponse(listMediaUseCase(params.limit, params.offset).map { it.toMediaResponse() }))
    }
    postAction<MediaApi> {
        val uploaded = uploadParts(call.receiveMultipart(formFieldLimit = MAX_UPLOAD_BYTES))
        val first = uploaded.firstOrNull() ?: return@postAction call.respond(HttpStatusCode.BadRequest, "No file in the request.")
        call.respond(first.toUploadMediaResponse())
    }
    post<MediaApi.Import, ImportMediaRequest> { _, request ->
        call.respond(import(request).toUploadMediaResponse())
    }
    get<MediaApi.Id> { params ->
        val media = getMediaUseCase(params.id)
            ?: return@get call.respond(HttpStatusCode.NotFound, "Media ${params.id} not found")
        call.respond(media.toMediaResponse())
    }
    delete<MediaApi.Id> { params ->
        if (deleteMediaUseCase(params.id)) call.respond(HttpStatusCode.NoContent)
        else call.respond(HttpStatusCode.NotFound, "Media ${params.id} not found")
    }
}
