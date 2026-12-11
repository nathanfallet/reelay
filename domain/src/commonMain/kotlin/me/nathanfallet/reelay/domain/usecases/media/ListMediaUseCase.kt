package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset

/** Lists the media assets, newest first. */
interface ListMediaUseCase {

    suspend operator fun invoke(limit: Long = 50, offset: Long = 0): List<MediaAsset>

}
