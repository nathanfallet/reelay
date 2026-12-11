package me.nathanfallet.reelay.domain.usecases.media

/**
 * Deletes a media asset and its file. Refused while a post still uses it.
 *
 * @return False when the asset does not exist.
 * @throws MediaInUseException when a post uses it.
 */
interface DeleteMediaUseCase {

    suspend operator fun invoke(id: Long): Boolean

}

class MediaInUseException(id: Long) : IllegalStateException("Media $id is used by a post: delete or edit the post first.")
