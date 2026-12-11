package me.nathanfallet.reelay.domain.usecases.posts

/**
 * Deletes a post from reelay, with its publications and their history. Refused while anything of it
 * is live or in progress (its statistics would go with it); cancel it, or keep it. False when unknown.
 */
interface DeletePostUseCase {

    suspend operator fun invoke(id: Long): Boolean

}
