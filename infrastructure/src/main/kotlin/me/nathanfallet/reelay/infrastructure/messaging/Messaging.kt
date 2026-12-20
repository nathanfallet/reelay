package me.nathanfallet.reelay.infrastructure.messaging

/** Topology + routing constants for the reelay message broker. */
object Messaging {
    const val EXCHANGE = "reelay"
    const val QUEUE = "reelay-queue"

    /** Publish one publication (a post on one account). */
    const val ROUTING_PUBLISH = "publications.publish"

    /** Capture a metric snapshot of one publication. */
    const val ROUTING_SNAPSHOT = "publications.snapshot"

    /** Fetch the new comments of one publication and run its comment triggers. */
    const val ROUTING_COMMENTS = "publications.comments"

    /** Refresh the OAuth tokens of one account before they expire. */
    const val ROUTING_REFRESH_TOKENS = "accounts.refresh-tokens"

    /** Import the posts already live on one account (whole history first, then what is new). */
    const val ROUTING_IMPORT = "accounts.import"

    /** Read one account's followers, following and posts count. */
    const val ROUTING_ACCOUNT_SNAPSHOT = "accounts.snapshot"

    /** Read one watched account (someone else's) and its latest posts. */
    const val ROUTING_WATCH_READ = "watch.read"

    /** A comment a platform pushed (webhook), as JSON: stored and answered right away. */
    const val ROUTING_COMMENT_NOTIFICATION = "comments.notification"
}
