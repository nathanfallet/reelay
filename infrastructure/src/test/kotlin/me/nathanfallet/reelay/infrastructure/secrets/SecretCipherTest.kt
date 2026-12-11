package me.nathanfallet.reelay.infrastructure.secrets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class SecretCipherTest {

    private val cipher = SecretCipher(ByteArray(32) { it.toByte() })

    @Test
    fun `a sealed value opens back in its own context`() {
        val sealed = cipher.seal("app-secret", "setting:instagram.appSecret")

        assertEquals("app-secret", cipher.open(sealed, "setting:instagram.appSecret"))
        assertFalse(sealed.contains("app-secret"))
    }

    @Test
    fun `sealing twice never gives the same envelope`() {
        assertNotEquals(cipher.seal("x", "ctx"), cipher.seal("x", "ctx"))
    }

    @Test
    fun `a value moved to another context does not open`() {
        val sealed = cipher.seal("token", "account:INSTAGRAM:1")

        assertFailsWith<SecretDecryptionException> { cipher.open(sealed, "account:INSTAGRAM:2") }
    }

    @Test
    fun `another key does not open it, and the error carries no value`() {
        val sealed = cipher.seal("token", "ctx")
        val other = SecretCipher(ByteArray(32) { 7 })

        val error = assertFailsWith<SecretDecryptionException> { other.open(sealed, "ctx") }
        assertFalse(error.message!!.contains("token"))
    }

    @Test
    fun `garbage is refused`() {
        assertFailsWith<SecretDecryptionException> { cipher.open("v1:not-base64!!", "ctx") }
        assertFailsWith<SecretDecryptionException> { cipher.open("plain", "ctx") }
    }

}
