package me.nathanfallet.reelay.domain.usecases.watch

/** Usernames and post links as people paste them. */
object WatchLinks {

    private val USERNAME = Regex("^[a-z0-9._]{1,30}$")
    private val PROFILE_LINK = Regex("instagram\\.com/([A-Za-z0-9._]{1,30})/?(?:[?#].*)?$")
    private val POST_LINK = Regex("instagram\\.com/(?:[A-Za-z0-9._]+/)?(?:p|reel|reels|tv)/([A-Za-z0-9_-]+)")

    /** "@Some.Name", "some.name" or a profile link → "some.name"; null when it is none of those. */
    fun username(input: String): String? {
        val trimmed = input.trim()
        val raw = PROFILE_LINK.find(trimmed)?.groupValues?.get(1) ?: trimmed.removePrefix("@")
        return raw.lowercase().takeIf { USERNAME.matches(it) }
    }

    /** The code of a post link (instagram.com/reel/{code}/ or /p/{code}/), null when it is not one. */
    fun shortcode(link: String): String? = POST_LINK.find(link)?.groupValues?.get(1)

}
