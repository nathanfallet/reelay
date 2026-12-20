package me.nathanfallet.reelay.presentation.views

/*
 * View models of the dashboard pages. Everything is pre-formatted (times in the configured time zone,
 * "—" for a metric the platform does not give) so the templates stay logic-free.
 */

/** A notice shown at the top of a page after an action: [ok] true for success, false for an error. */
data class NoticeView(val message: String, val ok: Boolean)

/** A publication with its post, account and latest numbers. */
data class PublicationRowView(
    val id: Long,
    val postId: Long,
    val postLabel: String,
    val account: String,
    val platform: String,
    val method: String,
    val state: String,
    val stateClass: String,
    val time: String,
    val timeSort: Long,
    val url: String?,
    val error: String?,
    val views: String,
    val viewsSort: Long,
    val reach: String,
    val likes: String,
    val comments: String,
    val shares: String,
    val saves: String,
    val checkpoint: String,
    val canRetry: Boolean,
)

data class StatCardView(val title: String, val value: String, val hint: String, val href: String)

data class OverviewView(
    val layout: LayoutView,
    val stats: List<StatCardView>,
    val upcoming: List<PublicationRowView>,
    val top: List<PublicationRowView>,
    val alerts: List<AlertView>,
    val comments: List<CommentView>,
    val hasAccounts: Boolean,
)

data class PostRowView(
    val id: Long,
    val label: String,
    val status: String,
    val statusClass: String,
    val platforms: String,
    val time: String,
    val timeSort: Long,
    val mediaCount: Int,
)

data class PostsView(
    val layout: LayoutView,
    val posts: List<PostRowView>,
    val notice: NoticeView?,
)

data class MediaView(
    val id: Long,
    val fileName: String,
    val kind: String,
    val details: String,
    val created: String,
    val checked: Boolean,
)

data class AccountOptionView(val id: Long, val label: String, val checked: Boolean)

data class NewPostView(
    val layout: LayoutView,
    val accounts: List<AccountOptionView>,
    val media: List<MediaView>,
    val title: String,
    val caption: String,
    val hashtags: String,
    val scheduledAt: String,
    val aiGenerated: Boolean,
    val trialReel: String,
    val shareToFeed: Boolean,
    val timeZone: String,
    val error: String?,
)

data class SnapshotRowView(
    val account: String,
    val checkpoint: String,
    val captured: String,
    val views: String,
    val reach: String,
    val likes: String,
    val comments: String,
    val shares: String,
    val saves: String,
    val averageWatch: String,
    val completion: String,
)

data class TriggerView(
    val id: Long,
    val keyword: String,
    val dmMessage: String,
    val publicReply: String?,
    val active: Boolean,
)

data class DeliveryView(
    val recipient: String,
    val dmStatus: String,
    val dmClass: String,
    val dmError: String?,
    val publicReplyStatus: String?,
    val publicReplyError: String?,
    val time: String,
    /** When the person opened the DM, from Instagram's read receipt. */
    val seen: String? = null,
)

data class ReplyView(val kind: String, val text: String, val status: String, val statusClass: String, val error: String?, val time: String)

data class CommentView(
    val id: Long,
    val author: String,
    val text: String,
    val time: String,
    val state: String,
    val stateClass: String,
    val account: String,
    val postId: Long?,
    val postLabel: String,
    val replies: List<ReplyView>,
    val canReply: Boolean,
    val ignored: Boolean,
)

data class PostDetailView(
    val layout: LayoutView,
    val id: Long,
    val title: String?,
    val caption: String,
    val hashtags: String,
    val options: List<String>,
    val status: String,
    val statusClass: String,
    val scheduledAt: String,
    val created: String,
    val media: List<MediaView>,
    val publications: List<PublicationRowView>,
    val chartJson: String?,
    val retentionJson: String?,
    val snapshots: List<SnapshotRowView>,
    /** The first live publication's views by age against its account's median (dashed). */
    val curveJson: String? = null,
    val triggers: List<TriggerView>,
    val deliveries: List<DeliveryView>,
    /** "3 sent · 2 seen · 1 failed", for the DM log's header. */
    val deliverySummary: String? = null,
    val comments: List<CommentView>,
    val accounts: List<AccountOptionView>,
    val canCancel: Boolean,
    val canDelete: Boolean,
    val supportsTriggers: Boolean,
    val notice: NoticeView?,
)

data class PlatformCardView(
    val slug: String,
    val label: String,
    val configured: Boolean,
    val method: String,
    val capabilities: List<String>,
)

data class AccountView(
    val id: Long,
    val platform: String,
    val username: String,
    val displayName: String?,
    val status: String,
    val statusClass: String,
    val statusMessage: String?,
    val maxPostsPerDay: String,
    val minGapMinutes: String,
    val connected: String,
    val lastImport: String,
    val importError: String?,
)

data class AccountsView(
    val layout: LayoutView,
    val platforms: List<PlatformCardView>,
    val accounts: List<AccountView>,
    val defaultMaxPostsPerDay: String,
    val defaultMinGapMinutes: String,
    val notice: NoticeView?,
)

data class FilterView(val label: String, val href: String, val active: Boolean)

data class CommentsView(
    val layout: LayoutView,
    val filters: List<FilterView>,
    val comments: List<CommentView>,
    val notice: NoticeView?,
)

data class AlertView(
    val id: Long,
    val kind: String,
    val kindClass: String,
    val message: String,
    val account: String,
    val time: String,
    val acknowledged: Boolean,
    val postId: Long?,
)

data class AlertsView(
    val layout: LayoutView,
    val alerts: List<AlertView>,
    val showAll: Boolean,
    val notice: NoticeView?,
)

/** The stats page: the accounts at a glance, their days, and the posts table. */
data class StatsView(
    val layout: LayoutView,
    val accounts: List<AccountCardView>,
    val viewsChartJson: String?,
    val followersChartJson: String?,
    val posts: List<PostStatsRowView>,
    val periods: List<StatsFilterView>,
    val accountFilters: List<StatsFilterView>,
    val trialFilter: StatsFilterView,
)

data class StatsFilterView(val label: String, val href: String, val active: Boolean)

data class AccountCardView(
    val username: String,
    val platform: String,
    val followers: String,
    val followersGained7d: String?,
    val medianViews24h: String,
    val outliers: String,
    val today: String,
    val yesterday: String,
)

/**
 * One row of the posts table. The `*Sort` fields are the raw numbers the table sorts on (-1 when
 * unknown), the others are what it shows.
 */
data class PostStatsRowView(
    val postId: Long,
    val label: String,
    val account: String,
    val published: String,
    val publishedSort: Long,
    val age: String,
    val ageSort: Double,
    val views: String,
    val viewsSort: Long,
    val reach: String,
    val reachSort: Long,
    val h2: String,
    val h2Sort: Double,
    val h24Views: String,
    val h24ViewsSort: Long,
    val h24Median: String,
    /** Views at 24 h ÷ the account's median at 24 h. */
    val medianMultiple24h: String,
    val medianMultiple24hSort: Double,
    val medianMultiple24hClass: String,
    val d3: String,
    val d3Sort: Double,
    val likes: String,
    val comments: String,
    val shares: String,
    val saves: String,
    val skip: String,
    val averageWatch: String,
    val dms: Int,
    val trial: String,
)
