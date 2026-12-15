package me.nathanfallet.reelay.domain.models.settings

/**
 * Every runtime setting reelay knows. Only the infrastructure (database, RabbitMQ, encryption key)
 * comes from the environment; all of these are set on the Settings page (or the API / MCP) and stored
 * in the database. [secret] values are sealed at rest and never read back by any surface.
 *
 * [key] is the stable identifier stored in the database: never rename one.
 */
enum class Setting(
    val key: String,
    val group: SettingGroup,
    val label: String,
    val description: String,
    val type: SettingType = SettingType.TEXT,
    val secret: Boolean = false,
    val defaultValue: String? = null,
) {
    PUBLIC_BASE_URL(
        "general.publicBaseUrl", SettingGroup.GENERAL, "Public base URL",
        "HTTPS URL this instance is reachable at from the internet (e.g. https://reelay.example.com, or a " +
                "tunnel). OAuth redirect URIs are built from it, and Instagram downloads the media to publish " +
                "from signed links under it. Leave empty to use the URL of the current request.",
        SettingType.URL,
    ),
    TIME_ZONE(
        "general.timeZone", SettingGroup.GENERAL, "Time zone",
        "IANA time zone used to show and enter times in the dashboard (e.g. Europe/Paris, America/New_York). " +
                "Leave empty to use the server's. The API and MCP always speak ISO-8601 instants.",
    ),

    INSTAGRAM_APP_ID(
        "instagram.appId", SettingGroup.INSTAGRAM, "App ID",
        "With Unified login (Meta apps created since late 2026): the Meta app ID, under App settings > Basic. " +
                "With Instagram login (older apps): the Instagram app ID shown under API setup with Instagram login.",
    ),
    INSTAGRAM_APP_SECRET(
        "instagram.appSecret", SettingGroup.INSTAGRAM, "App secret",
        "The secret matching the app ID above: the Meta app secret with Unified login, the Instagram app " +
                "secret with Instagram login.", secret = true,
    ),
    INSTAGRAM_CONFIG_ID(
        "instagram.configId", SettingGroup.INSTAGRAM, "Unified login configuration ID",
        "The configuration created under API setup with Unified login > Configure your app. Set it to " +
                "connect accounts with Unified login; leave it empty for Instagram login (older apps).",
    ),
    INSTAGRAM_WEBHOOK_VERIFY_TOKEN(
        "instagram.webhookVerifyToken", SettingGroup.INSTAGRAM, "Webhook verify token",
        "Optional, for comments answered within seconds instead of at the next read: any random string, " +
                "typed again as the Verify token where the Meta app's webhook is configured, with " +
                "<public base URL>/webhooks/instagram as the callback URL and the comments field.", secret = true,
    ),
    INSTAGRAM_API_VERSION(
        "instagram.apiVersion", SettingGroup.INSTAGRAM, "Graph API version",
        "The Graph API version to call (graph.facebook.com with Unified login, graph.instagram.com with " +
                "Instagram login).", defaultValue = "v27.0",
    ),

    TIKTOK_CLIENT_KEY(
        "tiktok.clientKey", SettingGroup.TIKTOK, "Client key",
        "The client key of your TikTok app.",
    ),
    TIKTOK_CLIENT_SECRET(
        "tiktok.clientSecret", SettingGroup.TIKTOK, "Client secret",
        "The client secret of your TikTok app.", secret = true,
    ),

    YOUTUBE_CLIENT_ID(
        "youtube.clientId", SettingGroup.YOUTUBE, "OAuth client ID",
        "A \"Web application\" OAuth client ID from Google Cloud.",
    ),
    YOUTUBE_CLIENT_SECRET(
        "youtube.clientSecret", SettingGroup.YOUTUBE, "OAuth client secret",
        "The matching client secret.", secret = true,
    ),

    CADENCE_MAX_POSTS_PER_DAY(
        "publishing.maxPostsPerDay", SettingGroup.PUBLISHING, "Max posts per 24 h",
        "Default cap per account over any rolling 24 hours. Bursts get accounts throttled silently.",
        SettingType.INTEGER, defaultValue = "4",
    ),
    CADENCE_MIN_GAP_MINUTES(
        "publishing.minGapMinutes", SettingGroup.PUBLISHING, "Min gap (minutes)",
        "Default minimum time between two posts of the same account.",
        SettingType.INTEGER, defaultValue = "90",
    ),

    METRICS_MAX_AGE_DAYS(
        "monitoring.metricsMaxAgeDays", SettingGroup.MONITORING, "Age checkpoints until (days)",
        "Checkpoint snapshots, used to compare posts at the same age, are taken at H+1, H+2, H+6, H+24, " +
                "D+3, D+7, then weekly until this age. Every post is also refreshed regularly, whatever its age.",
        SettingType.INTEGER, defaultValue = "90",
    ),
    METRICS_REFRESH_HOURS(
        "monitoring.metricsRefreshHours", SettingGroup.MONITORING, "Refresh metrics every (hours)",
        "Besides the checkpoints, the metrics of every live post (old and imported ones included) are read " +
                "again this often, so the totals stay current.",
        SettingType.INTEGER, defaultValue = "24",
    ),
    COMMENTS_POLL_MINUTES(
        "monitoring.commentsPollMinutes", SettingGroup.MONITORING, "Comment polling interval (minutes)",
        "How often the comments of recent publications are fetched.",
        SettingType.INTEGER, defaultValue = "10",
    ),
    COMMENTS_MAX_AGE_DAYS(
        "monitoring.commentsMaxAgeDays", SettingGroup.MONITORING, "Poll comments for (days)",
        "Publications older than this stop being polled for comments.",
        SettingType.INTEGER, defaultValue = "30",
    ),
    THROTTLE_MIN_VIEWS_AT_H2(
        "monitoring.throttleMinViewsAtH2", SettingGroup.MONITORING, "Throttle alert: views at H+2",
        "Alert when a publication has fewer views than this two hours after going live.",
        SettingType.INTEGER, defaultValue = "10",
    ),
    THROTTLE_STREAK_LENGTH(
        "monitoring.throttleStreakLength", SettingGroup.MONITORING, "Throttle alert: streak length",
        "Alert when this many latest publications of an account all sit under the account median / divisor.",
        SettingType.INTEGER, defaultValue = "3",
    ),
    THROTTLE_MEDIAN_DIVISOR(
        "monitoring.throttleMedianDivisor", SettingGroup.MONITORING, "Throttle alert: median divisor",
        "See the streak length.",
        SettingType.INTEGER, defaultValue = "10",
    );

    companion object {
        fun fromKey(key: String): Setting? = entries.firstOrNull { it.key == key }
    }
}

/** How a setting value is validated and rendered. */
enum class SettingType { TEXT, URL, INTEGER }
