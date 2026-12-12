package me.nathanfallet.reelay.infrastructure.media

import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.withContext
import me.nathanfallet.reelay.domain.services.ImportedMedia
import me.nathanfallet.reelay.domain.services.MediaSources
import java.io.File
import java.net.URI
import java.nio.file.Files

/**
 * [MediaSources] for imports: a URL is first downloaded to a temporary file (so its name and type are
 * known before storing), a path is read in place. Both come back as a chunk stream.
 */
class HttpMediaSources(
    private val httpClient: HttpClient,
) : MediaSources {

    override suspend fun fromUrl(url: String): ImportedMedia {
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid URL: $url")
        }
        require(uri.scheme == "https" || uri.scheme == "http") { "Only http(s) URLs can be imported." }
        val temp = withContext(Dispatchers.IO) { Files.createTempFile("reelay-import-", ".tmp").toFile() }
        var contentType: String? = null
        var fileName: String? = null
        try {
            httpClient.prepareGet(url).execute { response ->
                if (!response.status.isSuccess()) {
                    throw IllegalArgumentException("Downloading $url failed: HTTP ${response.status.value}")
                }
                contentType = response.contentType()?.withoutParameters()?.toString()
                fileName = response.headers[HttpHeaders.ContentDisposition]
                    ?.let { ContentDisposition.parse(it).parameter(ContentDisposition.Parameters.FileName) }
                val channel = response.bodyAsChannel()
                withContext(Dispatchers.IO) {
                    temp.outputStream().use { out ->
                        val buffer = ByteArray(CHUNK)
                        while (true) {
                            val read = channel.readAvailable(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
        val name = fileName ?: uri.path.substringAfterLast('/').ifBlank { "download" }
        return ImportedMedia(
            fileName = name,
            contentType = contentType?.takeIf { it != "application/octet-stream" } ?: guessContentType(name),
            chunks = temp.chunks().onCompletion { temp.delete() },
        )
    }

    override suspend fun fromPath(path: String): ImportedMedia {
        val file = File(path)
        require(file.isFile) { "No file at $path." }
        val contentType = guessContentType(file.name)
        // Only media files: an import must never become a way to read arbitrary files of the server.
        require(contentType.startsWith("video/") || contentType.startsWith("image/")) {
            "Only video and image files can be imported (mp4, mov, webm, jpg, png, webp)."
        }
        return ImportedMedia(file.name, contentType, file.chunks())
    }

    private fun File.chunks(): Flow<ByteArray> = flow {
        inputStream().use { input ->
            val buffer = ByteArray(CHUNK)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                emit(buffer.copyOf(read))
            }
        }
    }.flowOn(Dispatchers.IO)

    private companion object {
        const val CHUNK = 1024 * 1024
    }

}

/** The content type of a media file, from its extension. */
fun guessContentType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
    "mp4", "m4v" -> "video/mp4"
    "mov" -> "video/quicktime"
    "webm" -> "video/webm"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    else -> "application/octet-stream"
}
