package me.nathanfallet.reelay.domain.models.platforms

/**
 * What a platform adapter can do, as checked in the official docs (see docs/PLATFORMS.md). The domain
 * never asks an adapter for a capability it did not declare.
 */
enum class Capability(val label: String) {
    PUBLISH_VIDEO("Publish a video"),
    PUBLISH_CAROUSEL("Publish a carousel"),
    INBOX_DRAFT("Send to the app's inbox as a draft"),
    TRIAL_REEL("Trial reel"),
    AI_LABEL("AI-generated label"),
    NATIVE_SCHEDULE("Native scheduling"),
    METRICS("Metrics"),
    RETENTION_CURVE("Retention curve"),
    TRAFFIC_SOURCES("Traffic sources"),
    READ_COMMENTS("Read comments"),
    REPLY_TO_COMMENT("Reply to a comment"),
    PRIVATE_REPLY("Private reply (comment → DM)"),
    DELETE_POST("Delete a post"),
    IMPORT("Import the posts already published"),
    ACCOUNT_STATS("Followers and posts count of the account"),
    ACCOUNT_DISCOVERY("Read other public professional accounts (followers, posts and their views)"),
}
