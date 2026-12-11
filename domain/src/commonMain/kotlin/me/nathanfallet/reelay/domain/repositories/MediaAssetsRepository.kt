package me.nathanfallet.reelay.domain.repositories

import me.nathanfallet.reelay.domain.models.media.MediaAsset
import me.nathanfallet.reelay.domain.models.media.MediaAssetPayload

/** Reads and writes the media assets. */
interface MediaAssetsRepository {

    suspend fun list(limit: Long, offset: Long): List<MediaAsset>

    suspend fun get(id: Long): MediaAsset?

    suspend fun getAll(ids: Collection<Long>): List<MediaAsset>

    suspend fun getBySha256(sha256: String): MediaAsset?

    suspend fun create(payload: MediaAssetPayload): MediaAsset

    suspend fun delete(id: Long): Boolean

}
