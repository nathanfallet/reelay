package me.nathanfallet.reelay.domain.usecases.media

import me.nathanfallet.reelay.domain.models.media.MediaAsset

/** Reads one media asset. */
interface GetMediaUseCase {

    suspend operator fun invoke(id: Long): MediaAsset?

}
