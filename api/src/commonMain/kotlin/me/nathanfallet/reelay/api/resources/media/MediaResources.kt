package me.nathanfallet.reelay.api.resources.media

import io.ktor.resources.*
import kotlinx.serialization.Serializable

/** The media library. POST a multipart file to upload, or JSON to [Import]. */
@Serializable
@Resource("/api/media")
class MediaApi(val limit: Long = 50, val offset: Long = 0) {

    /** Imports a media from a URL, a server-side path, or base64 bytes. */
    @Serializable
    @Resource("import")
    class Import(val parent: MediaApi = MediaApi())

    @Serializable
    @Resource("{id}")
    class Id(val parent: MediaApi = MediaApi(), val id: Long)
}
