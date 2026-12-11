package me.nathanfallet.reelay.infrastructure.secrets

import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import java.util.*

/**
 * Resolves the 32-byte key the [SecretCipher] uses.
 *
 * 1. `REELAY_ENCRYPTION_KEY` (base64), when set: what a real deployment uses, kept in a secret manager.
 * 2. Otherwise the key file, created once with 32 random bytes (owner-only permissions), so a local
 *    `./gradlew :app:run` works the first time. Losing that file means setting the secrets again.
 */
object EncryptionKeyLoader {

    private val logger = LoggerFactory.getLogger(EncryptionKeyLoader::class.java)

    fun load(configuredKey: String, keyFile: String): ByteArray {
        if (configuredKey.isNotBlank()) return decode(configuredKey.trim(), "REELAY_ENCRYPTION_KEY")

        val file = File(keyFile)
        if (file.exists()) return decode(file.readText().trim(), file.path)

        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        file.absoluteFile.parentFile?.mkdirs()
        file.writeText(Base64.getEncoder().encodeToString(key))
        try {
            Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------"))
        } catch (_: UnsupportedOperationException) {
            // Not a POSIX file system (Windows): the file keeps the directory's permissions.
        }
        logger.warn(
            "No REELAY_ENCRYPTION_KEY: generated one into {}. Back it up, or set REELAY_ENCRYPTION_KEY " +
                    "in production — without it the stored secrets and tokens cannot be read.",
            file.path,
        )
        return key
    }

    private fun decode(base64: String, source: String): ByteArray {
        val key = try {
            Base64.getDecoder().decode(base64)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException("The encryption key from $source is not valid base64.", e)
        }
        check(key.size == 32) { "The encryption key from $source must be 32 bytes (openssl rand -base64 32)." }
        return key
    }

}
