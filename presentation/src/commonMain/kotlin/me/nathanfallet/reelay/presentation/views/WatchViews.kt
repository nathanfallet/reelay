package me.nathanfallet.reelay.presentation.views

/** The account watch page: followed accounts, then the posts to look at and what the winners share. */
data class WatchView(
    val layout: LayoutView,
    val notice: NoticeView?,
    val accounts: List<WatchAccountRowView>,
    val outliers: List<WatchVideoRowView>,
    val flops: List<WatchVideoRowView>,
    val winners: WatchProfileView,
    val losers: WatchProfileView,
    val multiples: List<StatsFilterView>,
    val periods: List<StatsFilterView>,
    val niches: List<StatsFilterView>,
    val minMultiple: String,
)

data class WatchAccountRowView(
    val id: Long,
    val username: String,
    val name: String?,
    val niche: String,
    val followers: String,
    val followersSort: Long,
    val followersGained7d: String,
    val videos: Int,
    val medianViews: String,
    val medianViewsSort: Long,
    val previousMedianViews: String,
    val medianShift: String,
    /** "pill-bad" or "pill-ok" on a median break. */
    val medianShiftClass: String,
    val outliers: Int,
    val flops: Int,
    val lastRead: String,
    val error: String?,
)

data class WatchVideoRowView(
    val username: String,
    val niche: String,
    val link: String?,
    val label: String,
    val type: String,
    val published: String,
    val publishedSort: Long,
    val age: String,
    val ageSort: Double,
    val views: String,
    val viewsSort: Long,
    val comparedAt: String,
    val accountMedian: String,
    val medianMultiple: String,
    val medianMultipleSort: Double,
    val medianMultipleClass: String,
    val likeRate: String,
    val commentRate: String,
)

data class WatchProfileView(
    val count: Int,
    val medianViews: String,
    val medianMultiple: String,
    val medianCaptionLength: String,
    val medianLikeRate: String,
    val medianCommentRate: String,
    val hoursUtc: String,
    val mediaTypes: String,
)
