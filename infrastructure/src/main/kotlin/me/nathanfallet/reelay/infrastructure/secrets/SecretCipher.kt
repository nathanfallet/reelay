package me.nathanfallet.reelay.infrastructure.secrets

import java.security.SecureRandom
import java.util.*
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Seals the secrets reelay keeps in its database (platform app secrets, account tokens): a versioned
 * AES-256-GCM envelope, `v1:<base64url(nonce ‖ ciphertext ‖ tag)>`.
 *
 * The [context] is authenticated (AAD) but not stored: it binds a ciphertext to where it belongs
 * (`setting:instagram.appSecret`, `account:INSTAGRAM:1784…`), so a sealed value copied into another
 * row does not decrypt there.
 */
class SecretCipher(key: ByteArray, private val random: SecureRandom = SecureRandom()) {

    private val secret = SecretKeySpec(
        key.copyOf().also { require(it.size == 32) { "An AES-256 key must be exactly 32 bytes." } },
        "AES",
    )

    fun seal(plaintext: String, context: String): String {
        require(context.isNotBlank())
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(context.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(nonce + encrypted)
    }

    fun open(envelope: String, context: String): String {
        require(context.isNotBlank())
        try {
            require(envelope.startsWith(PREFIX))
            val bytes = Base64.getUrlDecoder().decode(envelope.removePrefix(PREFIX))
            require(bytes.size >= NONCE_BYTES + TAG_BITS / 8)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(TAG_BITS, bytes.copyOfRange(0, NONCE_BYTES)))
            cipher.updateAAD(context.toByteArray(Charsets.UTF_8))
            return cipher.doFinal(bytes.copyOfRange(NONCE_BYTES, bytes.size)).toString(Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            throw SecretDecryptionException()
        } catch (_: java.security.GeneralSecurityException) {
            throw SecretDecryptionException()
        }
    }

    private companion object {
        const val PREFIX = "v1:"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
    }

}

/**
 * A sealed value that does not open: another encryption key, or a value moved to another row. The
 * message never carries the value.
 */
class SecretDecryptionException :
    Exception("Unable to decrypt a stored secret: was REELAY_ENCRYPTION_KEY changed? Set the secret again.")
