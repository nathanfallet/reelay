package me.nathanfallet.reelay.infrastructure.secrets

/**
 * The instance's 256-bit encryption key, loaded once by [EncryptionKeyLoader]. Everything that needs a
 * key derives its own from this one (secret sealing, media link signatures).
 */
class EncryptionKey(val bytes: ByteArray) {
    override fun toString(): String = "EncryptionKey(***)"
}
