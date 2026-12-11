package me.nathanfallet.reelay.infrastructure.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.settings.Setting
import me.nathanfallet.reelay.domain.services.MediaLinks
import me.nathanfallet.reelay.domain.services.RuntimeSettings
import java.net.URLEncoder
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * [MediaLinks] as signed, expiring URLs served by reelay itself:
 * `<public base URL>/media-files/<id>/<expires>/<signature>/<file name>`.
 *
 * The signature is an HMAC-SHA256 of `<id>:<expires>` under a key derived from the encryption key (so
 * the encryption key itself is never used as is). A link lives [lifetime]: long enough for the platform
 * to fetch the file (an Instagram container is valid 24 h), short enough not to stay a public mirror.
 */
class SignedMediaLinks(
    encryptionKey: ByteArray,
    private val runtimeSettings: RuntimeSettings,
    private val lifetime: Duration = 24.hours,
    private val clock: Clock = Clock.System,
) : MediaLinks {

    private val key: ByteArray = Mac.getInstance(ALGORITHM).run {
        init(SecretKeySpec(encryptionKey, ALGORITHM))
        doFinal("reelay media links".toByteArray())
    }

    override suspend fun publicUrl(asset: MediaAsset): String {
        val base = runtimeSettings.require(Setting.PUBLIC_BASE_URL)
        val expires = (clock.now() + lifetime).epochSeconds
        val name = URLEncoder.encode(asset.fileName, Charsets.UTF_8).replace("+", "%20")
        return "$base/media-files/${asset.id}/$expires/${sign(asset.id, expires)}/$name"
    }

    override fun verify(mediaId: Long, expiresAtEpochSeconds: Long, signature: String): Boolean {
        if (expiresAtEpochSeconds < clock.now().epochSeconds) return false
        return MessageDigest.isEqual(sign(mediaId, expiresAtEpochSeconds).toByteArray(), signature.toByteArray())
    }

    private fun sign(mediaId: Long, expires: Long): String =
        Mac.getInstance(ALGORITHM).run {
            init(SecretKeySpec(key, ALGORITHM))
            doFinal("$mediaId:$expires".toByteArray()).joinToString("") { "%02x".format(it) }
        }

    private companion object {
        const val ALGORITHM = "HmacSHA256"
    }

}
