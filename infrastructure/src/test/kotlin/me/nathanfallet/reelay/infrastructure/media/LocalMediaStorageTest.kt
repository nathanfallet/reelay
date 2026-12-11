package me.nathanfallet.reelay.infrastructure.media

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LocalMediaStorageTest {

    private val storage = LocalMediaStorage(createTempDirectory("reelay-media").toString())

    @Test
    fun `a file is written in chunks, fingerprinted, and read back by range`() = runTest {
        val bytes = ByteArray(5000) { (it % 251).toByte() }

        val stored = storage.write("my video (1).mp4", flowOf(bytes.copyOfRange(0, 1000), bytes.copyOfRange(1000, 5000)))

        assertEquals(5000, stored.sizeBytes)
        assertEquals(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }, stored.sha256)
        assertContentEquals(bytes.copyOfRange(4000, 5000), storage.read(stored.storageKey, 4000, 4096))
        assertEquals(0, storage.read(stored.storageKey, 5000, 10).size)
        assertEquals(true, stored.storageKey.endsWith("my_video__1_.mp4"))
    }

    @Test
    fun `a key cannot escape the storage directory`() {
        assertFailsWith<IllegalArgumentException> { storage.resolve("../../etc/passwd") }
    }

}
