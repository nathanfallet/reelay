package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset

/**
 * Checks a signed media link (as fetched by a platform) and returns the asset it points to, or null
 * when the signature is wrong, the link expired or the media is gone.
 */
interface OpenMediaLinkUseCase {

    suspend operator fun invoke(mediaId: Long, expiresAtEpochSeconds: Long, signature: String): MediaAsset?

}
