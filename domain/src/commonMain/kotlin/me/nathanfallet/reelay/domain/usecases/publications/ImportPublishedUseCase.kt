package me.nathanfallet.reelay.domain.usecases.publications

/**
 * Imports the posts already live on an account (published before reelay, by hand in the app, or with
 * another tool), so they are measured like the others. The first import reads the whole history; the
 * next ones only what is new. Each post found becomes a post with one IMPORTED publication, never
 * twice. Imported posts have no comment trigger, so no message is ever sent on their old comments.
 */
interface ImportPublishedUseCase {

    suspend operator fun invoke(accountId: Long): ImportResult

}

/** What an import found: how many posts were new, or why it could not run. */
data class ImportResult(val imported: Int, val error: String? = null)
