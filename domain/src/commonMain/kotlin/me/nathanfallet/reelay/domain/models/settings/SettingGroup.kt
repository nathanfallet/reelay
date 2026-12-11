package me.nathanfallet.reelay.domain.models.settings

/** How the Settings page groups the runtime settings. */
enum class SettingGroup(val label: String, val description: String) {
    GENERAL(
        "General",
        "Where this reelay instance is reachable from outside. Needed for the OAuth callbacks and for " +
                "the platforms that pull media from a URL.",
    ),
    INSTAGRAM(
        "Instagram",
        "Your Meta app with the \"Instagram API with Instagram Login\" product. See the README for the steps.",
    ),
    TIKTOK("TikTok", "Your TikTok for Developers app (Login Kit + Content Posting API)."),
    YOUTUBE("YouTube", "Your Google Cloud OAuth client with the YouTube Data and Analytics APIs enabled."),
    VISION(
        "Vision model",
        "Reads retention curves from screenshots (Instagram / TikTok Studio), which no API exposes.",
    ),
    PUBLISHING("Publishing guard-rails", "Defaults for every account; each account can override the cadence."),
    MONITORING("Monitoring", "Metric snapshots, comment polling and the throttle detector."),
}
