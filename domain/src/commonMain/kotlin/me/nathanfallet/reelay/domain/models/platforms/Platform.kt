package me.nathanfallet.reelay.domain.models.platforms

/** A short-video platform reelay has an adapter for. The name is stored: never rename an entry. */
enum class Platform(val label: String) {
    INSTAGRAM("Instagram"),
    TIKTOK("TikTok"),
    YOUTUBE("YouTube"),
    ;

    /** The lowercase name used in URLs (`/oauth/instagram/callback`). */
    val slug: String get() = name.lowercase()

    companion object {
        fun fromSlug(slug: String): Platform? = entries.firstOrNull { it.slug == slug.lowercase() || it.name == slug.uppercase() }
    }
}
