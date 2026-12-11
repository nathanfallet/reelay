package me.nathanfallet.reelay.infrastructure.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import me.nathanfallet.reelay.domain.models.media.MediaProbeResult
import me.nathanfallet.reelay.domain.models.media.StoredFile
import me.nathanfallet.reelay.domain.services.MediaStorage
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * [MediaStorage] in a local directory (`REELAY_MEDIA_DIR`, `./data/media` by default). Files are laid
 * out as `yyyy-MM/<uuid>-<name>`; the storage key is that relative path.
 */
class LocalMediaStorage(
    directory: String,
) : MediaStorage {

    private val root = File(directory).absoluteFile

    override suspend fun write(fileName: String, chunks: Flow<ByteArray>): StoredFile {
        val month = Clock.System.now().toString().take(7)
        val key = "$month/${Uuid.random()}-${sanitize(fileName)}"
        val file = resolve(key)
        withContext(Dispatchers.IO) { file.parentFile.mkdirs() }
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        try {
            withContext(Dispatchers.IO) {
                file.outputStream().buffered().use { out ->
                    chunks.collect { chunk ->
                        digest.update(chunk)
                        size += chunk.size
                        out.write(chunk)
                    }
                }
            }
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
        return StoredFile(key, size, digest.digest().joinToString("") { "%02x".format(it) })
    }

    override suspend fun read(storageKey: String, offset: Long, length: Int): ByteArray = withContext(Dispatchers.IO) {
        RandomAccessFile(resolve(storageKey), "r").use { file ->
            if (offset >= file.length()) return@withContext ByteArray(0)
            val size = minOf(length.toLong(), file.length() - offset).toInt()
            val buffer = ByteArray(size)
            file.seek(offset)
            file.readFully(buffer)
            buffer
        }
    }

    override suspend fun delete(storageKey: String) {
        withContext(Dispatchers.IO) { resolve(storageKey).delete() }
    }

    override suspend fun probe(storageKey: String, contentType: String): MediaProbeResult =
        withContext(Dispatchers.IO) { MediaProbe.probe(resolve(storageKey), contentType) }

    /** The file of [storageKey], refusing any key that would leave the storage directory. */
    fun resolve(storageKey: String): File {
        val file = File(root, storageKey).canonicalFile
        require(file.path.startsWith(root.canonicalPath + File.separator)) { "Invalid storage key" }
        return file
    }

    private fun sanitize(fileName: String): String =
        fileName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(120)
            .ifBlank { "media" }

}
