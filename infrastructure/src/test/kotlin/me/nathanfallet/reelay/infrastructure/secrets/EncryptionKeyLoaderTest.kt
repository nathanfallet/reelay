package me.nathanfallet.reelay.infrastructure.secrets

import java.io.File
import java.util.*
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class EncryptionKeyLoaderTest {

    private val dir = createTempDirectory("reelay-key").toFile()

    @Test
    fun `the configured key wins`() {
        val key = ByteArray(32) { 1 }

        val loaded = EncryptionKeyLoader.load(Base64.getEncoder().encodeToString(key), File(dir, "k").path)

        assertContentEquals(key, loaded)
    }

    @Test
    fun `without a configured key one is generated once, then reused`() {
        val file = File(dir, "nested/encryption.key")

        val first = EncryptionKeyLoader.load("", file.path)
        val second = EncryptionKeyLoader.load("", file.path)

        assertEquals(32, first.size)
        assertContentEquals(first, second)
    }

    @Test
    fun `a key of the wrong size is refused`() {
        assertFailsWith<IllegalStateException> {
            EncryptionKeyLoader.load(Base64.getEncoder().encodeToString(ByteArray(16)), File(dir, "k").path)
        }
    }

}
