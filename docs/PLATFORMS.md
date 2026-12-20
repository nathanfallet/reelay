# Platform capabilities

What each platform's **official** API lets reelay do, checked against the official documentation in
December 2026. This table drives the domain: every `PlatformAdapter` declares the capabilities below,
and reelay never asks an adapter for something it did not declare.

The detailed notes, with a source link for every claim, live next to this file:

- [Instagram Platform](platforms/instagram.md) — Instagram API with Unified Login (`graph.facebook.com`, new Meta apps) or with Instagram Login (`graph.instagram.com`, older apps), v27.0
- [TikTok for Developers](platforms/tiktok.md) — Login Kit, Content Posting API, Display API (+ Business API notes)
- [YouTube](platforms/youtube.md) — Data API v3 + Analytics API v2

Platform APIs move fast. When a row here disagrees with the platform's documentation, the
documentation wins: please open an issue or a pull request.

## Capability matrix

| Capability | Instagram (Instagram Login) | TikTok (developer APIs) | YouTube |
|---|---|---|---|
| **Publish a video** | ✅ Reel container → `media_publish`; media pulled from a **public URL** | ⚠️ Direct Post needs an app **audit** (unaudited: private only, 5 users/24 h) | ✅ `videos.insert`, resumable; no Short flag (vertical/square ≤ 3 min = Short) |
| **Upload to the app's inbox (draft)** | ❌ not documented | ✅ `video.upload` → the creator finishes posting in the app (5 pending/24 h) | — not needed |
| **Carousel / photos** | ✅ up to 20 images/videos mixed | ⚠️ photo posts, `PULL_FROM_URL` from a verified domain only | ❌ |
| **Trial reel** | ✅ `trial_params.graduation_strategy` = `MANUAL` / `SS_PERFORMANCE` | ❌ | ❌ |
| **AI-generated label** | ✅ `is_ai_generated` | ⚠️ `is_aigc` on Direct Post only (the creator sets it for inbox drafts) | ✅ `status.containsSyntheticMedia` |
| **Native scheduling** | ❌ → reelay's own queue | ❌ → reelay's own queue | ✅ `status.publishAt` (reelay uses its own queue anyway, for one cadence guard across platforms) |
| **Metrics** | ✅ `views`, `reach`, `likes`, `comments`, `shares`, `saved`, `reposts`, `total_interactions`, `ig_reels_avg_watch_time`, `ig_reels_video_view_total_time`, `reels_skip_rate`; up to 48 h lag | ⚠️ Display API: `view_count`, `like_count`, `comment_count`, `share_count` (public videos only) | ✅ Data API counts (near real time) + Analytics `views`, `engagedViews`, watch time, `averageViewDuration`, `averageViewPercentage`, `shares`, `subscribersGained` (48–72 h lag) |
| **Retention curve** | ❌ | ❌ | ✅ `elapsedVideoTimeRatio` × `audienceWatchRatio` (100 points; Shorts support not documented) |
| **Traffic sources** | ❌ per reel | ⚠️ Business API only (`impression_sources`) | ✅ `insightTrafficSourceType` (incl. `SHORTS`) |
| **Followers gained per post** | ❌ for reels | ❌ | ✅ `subscribersGained` |
| **Account followers over time** | ✅ `followers_count`, `follows_count`, `media_count` | ❌ (needs `user.info.stats`, not requested) | ✅ `channels.list` `statistics` (subscribers unless hidden) |
| **Read other accounts (watch)** | ⚠️ Business Discovery: professional accounts only, `followers_count` and media with `view_count`, `like_count` (unless hidden), `comments_count`; documented for the Facebook Login setup | ❌ | ❌ |
| **Read comments** | ✅ `GET /{media-id}/comments` | ⚠️ Business API only | ✅ `commentThreads.list` |
| **Reply to a comment** | ✅ `POST /{comment-id}/replies` | ⚠️ Business API only | ✅ `comments.insert` (`parentId`) |
| **Private reply (comment → DM)** | ✅ `POST /{ig-id}/messages` `recipient.comment_id`: one message, within 7 days, 750/h | ❌ (Business Messaging, gated) | ❌ no DM API |
| **Comment webhooks** | ⚠️ needs a Live app with Advanced Access (App Review + Business Verification) | ❌ | ❌ (WebSub covers uploads only) |
| **Delete a post** | ❌ with Instagram Login | ❓ endpoint not documented | ✅ `videos.delete` |
| **Access without review** | ✅ Standard Access: your own accounts, no App Review | ⚠️ sandbox ≤ 10 users; scopes need app approval | ✅ Personal/Testing mode (Testing: refresh tokens expire after 7 days) |
| **Token lifetime** | 60 days long-lived, refreshable after 24 h | access 2 h, refresh 180 days (rotated on every refresh) | access 1 h, refresh token long-lived (7 days in Testing) |
| **Quotas** | `content_publishing_limit` (50 posts/24 h), 400 containers/24 h, BUC `4800 × impressions`/24 h | init 6/min, status 30/min, ~15 posts/day/creator, Display 600/min | uploads: own bucket (100/day default); 10,000 units/day for the rest (comment reply 50) |

## The brief's hypotheses, checked

| Hypothesis | Verdict |
|---|---|
| Accounts with a role on the Meta app need no App Review | ✅ Standard Access covers accounts you own or manage, without App Review or Business Verification. Webhooks are the exception. |
| Reels, carousels, trial reels and the AI flag are publishable through the API | ✅ All four, with Instagram Login. Media must be reachable at a **public URL**: the resumable upload exists only with Facebook Login. |
| Private replies send one DM per comment, with a time limit | ✅ One message per comment, within **7 days** of the comment. Follow-ups only after the person answers (24 h window). |
| Instagram and TikTok give no retention curve through the API | ✅ Neither does. YouTube does (`elapsedVideoTimeRatio`), but Shorts support is not documented. |
| A YouTube upload costs ~1,600 of 10,000 units a day | ❌ Outdated. Since June 2026 uploads have their own quota bucket (100 a day by default). |
| TikTok inbox upload (`video.upload`) works without an audit | ⚠️ The docs restrict only Direct Post to audited apps. They say nothing either way for the inbox upload, so it has to be tested. |
| TikTok Display API gives views, likes, comments and shares | ✅ Exact fields: `view_count`, `like_count`, `comment_count`, `share_count`. Public videos only. |
| Unaudited TikTok direct posts are private, 5 users a day | ✅ `SELF_ONLY`, and the account itself must be private. |

## What it means for reelay

- **Instagram needs a public URL.** reelay serves each media file at a signed, expiring link under
  the *Public base URL* setting (a domain, or a tunnel to the local instance). The same URL hosts the
  OAuth callbacks.
- **Comments are polled.** Webhooks need App Review and Business Verification, which a self-hosted
  instance on its own accounts does not have. reelay polls the comments of recent publications on a
  schedule, which also works without a public URL.
- **reelay schedules everything itself.** No platform except YouTube schedules natively, and the
  cadence guard must see every account's queue in one place.
- **Metrics are snapshots.** Instagram lags up to 48 h and YouTube Analytics 48–72 h. Snapshots are
  taken at H+1, H+2, H+6, H+24, D+3, D+7, then weekly. Each snapshot stores whatever the platform
  returned at that moment, and a metric the platform does not provide stays `null`, never `0`.
- **API or nothing.** Every number comes from an official API, read in the background. Retention curves
  come from the YouTube Analytics API only; Instagram and TikTok expose none, so they have none.
- **TikTok starts with inbox drafts.** reelay uploads the video and the creator taps "post" in the app.
  The caption has to be pasted in the app, so reelay shows it. reelay then follows the draft through
  `status/fetch` until TikTok gives the public video id, and measures it from there by itself. Every
  publication records its method (`API_DIRECT`, `INBOX_DRAFT`, `MANUAL`), so reach can be compared by
  method before asking for an audit.
