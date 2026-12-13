# Instagram Platform: research for reelay

Research date: December 2026. Official sources only (developers.facebook.com). Latest Graph API version shown in the reference pages: **v27.0** ("The lastest API version is: v27.0" in the IG User Media, IG Media and Account Insights references). Some pages still show v25/v26 examples. If no version is given in a call, Meta uses the version current when the app was created (Media Insights page).

Legend: ✅ confirmed, ❌ refuted, ⚠️ partially, ❓ not documented.
The `docs/instagram-platform/...` and `documentation/instagram-platform/...` URL families both exist; the `.md` suffix on `documentation/` URLs returns a raw markdown copy.

Source shorthand used below:
- [OVERVIEW] https://developers.facebook.com/documentation/instagram-platform/overview.md
- [IGL-PUBLISH] https://developers.facebook.com/docs/instagram-platform/instagram-api-with-instagram-login/content-publishing
- [USER-MEDIA] https://developers.facebook.com/docs/instagram-platform/instagram-graph-api/reference/ig-user/media/
- [MEDIA] https://developers.facebook.com/documentation/instagram-platform/reference/instagram-media
- [MEDIA-INS] https://developers.facebook.com/documentation/instagram-platform/reference/instagram-media/insights
- [USER-INS] https://developers.facebook.com/documentation/instagram-platform/api-reference/instagram-user/insights
- [LOGIN] https://developers.facebook.com/docs/instagram-platform/instagram-api-with-instagram-login/business-login
- [CHANGELOG] https://developers.facebook.com/documentation/instagram-platform/changelog/
- [LIMIT] https://developers.facebook.com/documentation/instagram-platform/instagram-graph-api/reference/ig-user/content_publishing_limit.md
- [COMMENTS-GUIDE] https://developers.facebook.com/documentation/instagram-platform/comment-moderation.md
- [COMMENTS-REF] https://developers.facebook.com/documentation/instagram-platform/instagram-graph-api/reference/ig-media/comments.md
- [PRIV] https://developers.facebook.com/documentation/instagram-platform/private-replies.md
- [MSG] https://developers.facebook.com/documentation/instagram-platform/instagram-api-with-instagram-login/messaging-api.md
- [WH] https://developers.facebook.com/documentation/instagram-platform/webhooks.md
- [WH-SETUP] https://developers.facebook.com/documentation/instagram-platform/webhooks/setup.md
- [WH-FIELDS] https://developers.facebook.com/documentation/instagram-platform/webhooks/fields.md
- [RATE] https://developers.facebook.com/docs/graph-api/overview/rate-limiting/
- [BLOG-DEC25] https://developers.facebook.com/blog/post/2025/12/03/instragram-api-updates/
- [MSG-START] https://developers.facebook.com/documentation/business-messaging/instagram-messaging/get-started

---

## 0. Update: new Meta apps only offer Unified Login

Since late October 2026, a newly created Meta app shows "API setup with Instagram login is not
available for newer apps. Your app uses API setup with Unified login instead." Existing Instagram
Login apps keep working, with no end date announced. reelay supports both: Unified Login when the
**Unified login configuration ID** setting is set, Instagram Login otherwise. Each account keeps the
setup that connected it (`AccountTokens.kind`).

Unified Login, per [UL-START], [UL-AUTH], [UL-MIGRATE], [IGL-MIGRATE]:

- Requires the use case "Manage messaging & content on Instagram", an app owned by a **business
  portfolio**, Facebook Login for Business, and a **configuration** (`config_id`) created under
  *API setup with Unified login > Configure your app > Create new configuration*. The default
  configuration grants `instagram_basic`, `instagram_manage_messages`, `instagram_manage_comments`,
  `instagram_content_publish` (+ ads permissions); `instagram_manage_insights` must be added with
  *Edit permissions*. Saving the configuration grants Standard Access (people with a role on the app).
- Login: `https://www.facebook.com/dialog/oauth?client_id=<Meta app ID>&config_id=…&redirect_uri=…&response_type=code`.
  Clients may log in with Facebook or Instagram credentials.
- Code exchange: `GET https://graph.facebook.com/v27.0/oauth/access_token` with the **Meta** app ID
  and secret ("not your Instagram app ID and secret"). The result is a Business Integration System
  User access token; "whether the access token expires depends on your configuration". reelay does not
  refresh it (the BISU token management API needs `business_management`): choose a configuration whose
  token never expires, or reconnect.
- `/me` is the system user, not the Instagram account. The accounts shared during the login come from
  `GET /me/assigned_instagram_accounts?fields=id,username` (one token covers all of them); this `id`
  equals the `user_id` of Instagram Login.
- Every call goes to `graph.facebook.com` with the Instagram account ID in the path instead of `/me`
  (`/{ig-user-id}/media`, `/media_publish`, `/messages` for private replies, which also need
  `instagram_manage_messages` [PRIV]). "Most request bodies stay the same."

Sources: [UL-START] https://developers.facebook.com/documentation/instagram-platform/instagram-api-with-unified-login/get-started ·
[UL-AUTH] https://developers.facebook.com/documentation/instagram-platform/instagram-api-with-unified-login/authentication ·
[UL-MIGRATE] https://developers.facebook.com/documentation/instagram-platform/instagram-api-with-unified-login/migration ·
[IGL-MIGRATE] https://developers.facebook.com/documentation/instagram-platform/instagram-api-with-instagram-login/migration-guide

The sections below were written for Instagram Login; the endpoints, limits and metrics also apply to
Unified Login with the host and path changes above.

## 1. Which API, OAuth, tokens, scopes

### 1.1 Three setups now exist (not two)

[OVERVIEW] describes three integration setups:

| | Unified Login | Instagram Login | Facebook Login |
|---|---|---|---|
| Meta recommendation | "Recommended for new integrations" | For existing Instagram Login integrations | For existing Page-linked integrations |
| Host | graph.facebook.com (+ rupload.facebook.com) | **graph.instagram.com** | graph.facebook.com (+ rupload.facebook.com) |
| Token | Business Integration System User token | Instagram User token | Facebook User/Page token |
| Needs Facebook Page | No | **No** | Yes (linked, admin-equivalent task access) |
| Needs business portfolio | Yes | No | Depends |
| Permissions | `instagram_basic`, `instagram_manage_*`, `instagram_content_publish` | `instagram_business_*` family | `instagram_*` + Page permissions (`pages_read_engagement`, ...) |

Source: [OVERVIEW], [IGL-PUBLISH] (host/token/permission table).

Verdict for business/creator accounts without a Facebook Page: ✅ Instagram Login works ("Both Unified Login and Instagram Login can serve professional accounts that have no Page", [OVERVIEW]). Unified Login also works without a Page but requires a business portfolio and is Meta's preferred choice for new builds. Instagram Login is the lighter path for an open-source self-hosted tool (user logs in with Instagram credentials, no portfolio).

Instagram Login limitations vs Facebook Login ([OVERVIEW], [MEDIA], [USER-MEDIA], [COMMENTS-REF]):
- No hashtag search, product tagging, partnership ads (note: the `is_paid_partnership` / `branded_content_sponsor_ids` container params are "Facebook Login only", [USER-MEDIA]).
- No Collaborators section (`collaborators` edge FB Login only; the `collaborators` container parameter is documented without a login restriction in [USER-MEDIA], but [OVERVIEW] lists "Collaborators: Not available" for Instagram Login, so treat as ⚠️, test it).
- No `/ordered_comments`, no `collaborative_media_comments` ([COMMENTS-GUIDE]).
- Media `media_product_type`, `caption` (as documented), `saved_count`, `shares_count`, `reposts_count`, `total_*_count` fields are marked "FB Login only" in the field table ([MEDIA]). The `insights` edge is available with Instagram Login since 2025-01-21 ([CHANGELOG]).
- `upload_type=resumable` / rupload: [IGL-PUBLISH] says "Facebook Login for Business only". Instagram Login = public `video_url` only.
- `DELETE /{media-id}`: Facebook Login only ([MEDIA]).
- `story_insights` webhook and insights webhooks: not supported with Instagram Login ([WH-FIELDS], [MEDIA-INS]).
- Native messaging (DMs) works with Instagram Login ([OVERVIEW]).

### 1.2 OAuth endpoints (Business Login for Instagram) [LOGIN]

| Step | Method + URL | Params |
|---|---|---|
| Authorize | GET (browser) `https://www.instagram.com/oauth/authorize` | `client_id` (Instagram App ID), `redirect_uri` (exact match with dashboard), `response_type=code`, `scope` (comma or space separated); optional `state`, `force_reauth=true`, `enable_fb_login` (default true) |
| Code to short-lived token | POST `https://api.instagram.com/oauth/access_token` (form) | `client_id`, `client_secret`, `grant_type=authorization_code`, `redirect_uri`, `code` |
| Short to long-lived | GET `https://graph.instagram.com/access_token` | `grant_type=ig_exchange_token`, `client_secret`, `access_token` (server-side only) |
| Refresh | GET `https://graph.instagram.com/refresh_access_token` | `grant_type=ig_refresh_token`, `access_token` (long-lived) |

- Code: valid 1 hour, single use; strip the trailing `#_` from the redirect ([LOGIN]).
- Short-lived token response: `data[]` with `access_token`, `user_id`, `permissions` ([LOGIN]). Short-lived token lifetime: ❓ not stated on that page.
- Long-lived token: 60 days (`expires_in` ~5183944 s) ([LOGIN]).
- Refresh: token must be at least 24 hours old, still valid, and the user must have granted `instagram_business_basic`; extends by 60 days. A token not refreshed within 60 days expires and cannot be refreshed ([LOGIN]). reelay must therefore refresh at least every ~59 days (e.g. weekly after day 1).
- Changelog: `force_reauth` added 2025-06-14; `enable_fb_login` deprecated then supported again on 2026-02-06 (default `true`) ([CHANGELOG]).
- Old `business_*` scopes stopped working 2025-01-27 ([LOGIN]).

### 1.3 Scope names (Instagram Login)

| Scope | Use | Source |
|---|---|---|
| `instagram_business_basic` | profile, media list, basic read; required alongside every other scope | [LOGIN], [WH-FIELDS] |
| `instagram_business_content_publish` | publishing, `content_publishing_limit` | [IGL-PUBLISH], [LIMIT] |
| `instagram_business_manage_comments` | read/reply/hide/delete comments, private replies, comment webhooks, `comment_enabled` update | [COMMENTS-GUIDE], [PRIV], [MEDIA] |
| `instagram_business_manage_messages` | Messaging API, messaging webhooks | [MSG] |
| `instagram_business_manage_insights` | media and account insights | [MEDIA-INS], [USER-INS] |

Note: [LOGIN] lists only the four scopes basic/content_publish/manage_messages/manage_comments in its "current" list; `instagram_business_manage_insights` is named in the insights references ([MEDIA-INS], [USER-INS]). The Facebook Login equivalents are `instagram_basic`, `instagram_content_publish`, `instagram_manage_comments`, `instagram_manage_messages`, `instagram_manage_insights`, `instagram_manage_contents` (delete).

---

## 2. App Review, access levels, Business Verification

- **Standard Access** (default): "intended for people with roles on the app, development, or testing"; sufficient "if you only serve accounts you own or manage". Warning: "some features might not work properly until your app has been granted Advanced Access." ([OVERVIEW])
- **Advanced Access**: needed to serve accounts you do not own or manage, or users with no role on the app / business portfolio. Requires **App Review and Business Verification**. ([OVERVIEW], [LOGIN])
- Hypothesis "accounts with a role on the app can use everything without App Review": ✅ for publishing, insights, comments, messaging in principle ([OVERVIEW], [MSG], [COMMENTS-GUIDE] all say Standard Access covers accounts you own/manage and have added in the App Dashboard). ⚠️ Caveats:
  - **Webhooks**: [WH-SETUP] says Advanced Access is required for `comments` and `live_comments` notifications (Instagram Login column: "Advanced Access"), and "All three setups need business verification for production access"; the app must be Live. So webhooks effectively need App Review + Business Verification even for own accounts. reelay should poll comments for self-hosted/dev-role usage.
  - The exact roles (admin/developer/tester) are not individually defined in [OVERVIEW]: ❓. In practice the Instagram account must be added in the dashboard (Instagram tester / app role); see the setup guide.
- Business Verification: required whenever Advanced Access is needed ([OVERVIEW]). Not required for Standard Access use. Private apps (reviewers cannot test) may request only `instagram_basic` and `instagram_manage_comments` ([OVERVIEW]).
- Implication for an open-source tool: each user creates their own Meta app, keeps it in Standard Access, adds their own account, and avoids webhooks (or goes through Business Verification).

---

## 3. Publishing

Base: `POST /{ig-user-id}/media` (container), `POST /{ig-user-id}/media_publish` (`creation_id`), `GET /{container-id}?fields=status_code`, `GET /{ig-user-id}/content_publishing_limit`. Instagram Login host is `graph.instagram.com` (`/me` allowed). Sources: [IGL-PUBLISH], [USER-MEDIA].

### 3.1 Hosting requirement

- ✅ Media must be on a **publicly accessible server**; Meta fetches it by cURL ([IGL-PUBLISH], [USER-MEDIA]). URLs should be US-ASCII only ([USER-MEDIA]).
- Resumable upload exists: `upload_type=resumable` on the container, then POST `https://rupload.facebook.com/ig-api-upload/<VERSION>/<CONTAINER_ID>` with headers `Authorization: OAuth <token>`, `offset` (usually 0), `file_size`, body = binary (or `file_url` header for a hosted file); success `{"success":true,"message":"Upload successful."}` ([IGL-PUBLISH], [USER-MEDIA]). But [IGL-PUBLISH] states it is **Facebook Login for Business only**. So with Instagram Login reelay must expose the video at a public HTTPS URL (S3/R2 presigned URL, or temporary tunnel).

### 3.2 Reels container parameters ([USER-MEDIA])

| Param | Notes |
|---|---|
| `media_type=REELS` | required |
| `video_url` | public URL, required for standard upload |
| `caption` | max 2200 chars, 30 hashtags, 20 @tags |
| `share_to_feed` | `true` = Feed + Reels tab, `false` = Reels tab only; neither guarantees Reels placement |
| `cover_url` | public image (JPEG, 8 MB max, sRGB); not 9:16 is center-cropped; takes precedence over `thumb_offset` |
| `thumb_offset` | ms; default 0 (first frame); ignored if `cover_url` present |
| `audio_name` | rename the reel audio, only once ("either while creating a reel or after from the audio page") |
| `collaborators` | up to 3 usernames (Feed image, Reels, Carousels; not Stories). ⚠️ see 1.1 for Instagram Login |
| `location_id` | ID of a Page with location data (found via Pages Search API); invalid gives `INSTAGRAM_PLATFORM_API__INVALID_LOCATION_ID`; not supported on carousel items. ⚠️ Pages Search is a Facebook Login-world API |
| `user_tags` | `[{username, x, y}]` (x,y required for images, optional for stories; for reels not specified: ❓) |
| `trial_params` | see section 4 |
| `is_ai_generated` | see section 5 |
| `upload_type=resumable` | FB Login only |
| `alt_text` | image only; "Reels and stories are not supported" |

Doc inconsistency: `share_to_feed` appears in carousel examples although tagged "Reels only" ([USER-MEDIA]). Music tagging "only available for original audio"; Reels cannot be carousel items; account privacy settings (remix) apply at publish ([USER-MEDIA]).

Audio API (2026-06-01): `GET /ig_audio?audio_type={music|original_sound}`, `GET /{ig_audio_id}`; "for apps using Facebook Login" ([CHANGELOG]). The container parameter to attach an `ig_audio_id`: ❓ not found in the pages read. New read-only media field `media_audio_type` (`MUSIC` / `ORIGINAL_SOUND`) ([CHANGELOG], [MEDIA]).

Reading back: a published reel returns `media_type=VIDEO`; use `media_product_type` (`REELS`, FB Login only per [MEDIA]) to identify it ([IGL-PUBLISH]). `is_shared_to_feed` and `is_ai_generated` are readable fields ([MEDIA]).

### 3.3 Reels video specs ([USER-MEDIA])

- Container MOV/MP4, no edit lists, moov atom at the front.
- Video: HEVC or H.264, progressive scan, closed GOP, 4:2:0; 23-60 FPS; max width 1920 columns; VBR max 25 Mbps.
- Audio: AAC, max 48 kHz, mono or stereo, 128 kbps.
- Aspect ratio between 0.01:1 and 10:1 (9:16 recommended).
- Duration **3 s to 15 min**; file size **max 300 MB**.
- Cover: JPEG, 8 MB max, sRGB, cropped to 9:16 (and to 1:1 when shared to feed).
- Whether a reel above 90 s is eligible for the Reels tab: ❓ not documented in the official pages read (third-party claims only; ignore).
- Stories for comparison: 3-60 s, 100 MB.

### 3.4 Carousels ([IGL-PUBLISH], [USER-MEDIA])

- Create each child: `POST /{ig-user-id}/media` with `is_carousel_item=true` and `image_url` or `video_url` (child video uses `media_type=VIDEO`); then parent with `media_type=CAROUSEL`, `children=<comma list or array>` up to **20**, `caption` on the parent only (caption not supported on children), then `media_publish`.
- ✅ Carousels can mix images and videos (up to 20 of images, videos or a mix). Reels cannot be carousel children. Images are cropped to the first image's ratio (default 1:1). A carousel counts as one post for rate limiting.
- `is_ai_generated`, `location_id` (not on items) and `poll_attachment` constraints: set on the parent, not children.
- Separate carousel video specs: ❓ not documented (no distinct spec page).

### 3.5 Container status polling ([IGL-PUBLISH])

`GET /{container-id}?fields=status_code`:
- `IN_PROGRESS`: still processing
- `FINISHED`: ready to publish
- `PUBLISHED`: already published
- `ERROR`: failed
- `EXPIRED`: not published within 24 hours

Meta advises polling once per minute, up to 5 minutes. Containers expire after 24 hours ([USER-MEDIA]). Video uploads are asynchronous: wait for `FINISHED` before `media_publish`.

### 3.6 Publishing limits

- Conflict in the docs: [IGL-PUBLISH] general section says **100** API-published posts per rolling 24 h (enforced at `media_publish`) while its carousel section says 50; [LIMIT] says `config.quota_total` is "currently **50**" with `quota_duration` 86400. [OVERVIEW search result for BUC page] also says 100. Treat as unresolved; read the live value from `content_publishing_limit` and design for the lower (50).
- `GET /{ig-user-id}/content_publishing_limit?fields=quota_usage,config&since=<unix, max 24h old>` returns `quota_usage` (default field) and `config.quota_total`, `config.quota_duration` ([LIMIT]). Example response in docs: `quota_usage: 2`, `quota_total: 50`, `quota_duration: 86400`. The doc example requests `rate_limit_settings` which does not match the response (`config`), a doc bug.
- Max **400 containers created per rolling 24 h** ([USER-MEDIA]).
- Meta suggests apps enforce the limit themselves, especially when scheduling ([IGL-PUBLISH]).
- Requirements: if the linked Page requires Page Publishing Authorization (PPA) or 2FA, it must be completed ([IGL-PUBLISH], [USER-MEDIA]). For Instagram Login without a Page: not relevant, ❓.
- Not supported: shopping tags/filters with images (JPEG only; MPO/JPS unsupported) ([IGL-PUBLISH]).

---

## 4. Trial reels

✅ `trial_params` exists ([USER-MEDIA], [IGL-PUBLISH]). Added in the 2025-12-03 changelog, "for both login types" ([CHANGELOG], [BLOG-DEC25]).

- Only with `media_type=REELS`. Trial reels are shown only to non-followers.
- Object: `trial_params={"graduation_strategy":"MANUAL"}` or `{"graduation_strategy":"SS_PERFORMANCE"}`.
  - `MANUAL`: graduate manually in the Instagram app.
  - `SS_PERFORMANCE`: graduates automatically to followers if the reel performs well.
- URL-encode JSON params (`{` as `%7B`) ([IGL-PUBLISH]).
- Not documented: API call to graduate a trial reel, any status field/webhook for graduation, thresholds of `SS_PERFORMANCE`: ❓. Whether `trial_params` is allowed with `resumable` upload: the resumable syntax example omits it ([search summary of USER-MEDIA]); ❓.
- Reading back a trial flag on the media object: ❓ not documented in [MEDIA] fields.

---

## 5. AI-generated content label

✅ `is_ai_generated` (boolean) on `POST /{ig-user-id}/media`, introduced 2026-06-22 ([CHANGELOG]): "applies the AI info label". For carousels set only on the parent container; on children it errors ([IGL-PUBLISH], [USER-MEDIA]: "Not available for carousel children"). Readable back as `is_ai_generated` on the media object ([MEDIA]). Login-type restriction: none stated.

---

## 6. Scheduling

❓/❌ Not documented. No `scheduled_publish_time`-style parameter appears in [USER-MEDIA], [IGL-PUBLISH], [OVERVIEW] or [CHANGELOG]. Containers expire after 24 h, so a "create now, publish later" pattern only works within 24 h. [IGL-PUBLISH] explicitly says apps doing scheduling should enforce publishing limits themselves, implying scheduling is the app's job. Conclusion for reelay: schedule on our side; create the container shortly before the target time (video processing can take minutes; poll `status_code`) then `media_publish`.

---

## 7. Insights

### 7.1 Media insights: `GET /{media-id}/insights?metric=...` [MEDIA-INS]

Instagram Login: permissions `instagram_business_basic` + `instagram_business_manage_insights`; available since 2025-01-21 ([CHANGELOG]). Latest version noted v27.0.

REELS metrics currently documented:

| Metric | Notes |
|---|---|
| `views` | replaces plays/impressions; "in development" label |
| `reach` | estimated |
| `likes`, `comments`, `shares`, `saved`, `reposts` | organic only (ads excluded) |
| `total_interactions` | "in development" label |
| `ig_reels_avg_watch_time` | average play time |
| `ig_reels_video_view_total_time` | total play time incl. replays; "in development" |
| `reels_skip_rate` | share of initial views skipped within first 3 s (added 2025-12-03; estimated + in development) |
| `crossposted_views` | IG + FB views; errors if reel not shared to Facebook |
| `facebook_views` | plays on Facebook |
| `total_comments`, `total_likes`, `total_views` | include ads; **Facebook Login only** |

FEED has also `follows`, `profile_activity`, `profile_visits`; STORY has `navigation`, `replies`, `link_clicks`, `follows`, `profile_visits`.

Hypothesis check:
- `views`, `reach`, `likes`, `comments`, `shares`, `saved`, `total_interactions`, `ig_reels_avg_watch_time`, `ig_reels_video_view_total_time`: ✅ listed for REELS.
- `profile_visits`, `follows` per reel: ❌ listed for FEED and STORY, **not** for REELS.
- `replays` as a separate metric: ❌ not listed (replays are included in `ig_reels_video_view_total_time`).
- `plays`, `ig_reels_aggregated_all_plays_count`, `clips_replays_count`, `impressions`: deprecated. Per [CHANGELOG] (2025-01-21): deprecated from v22.0 and in all versions from **2025-04-21**; `impressions` still returns data for media created up to 2024-07-01, errors for media created on/after 2024-07-02 ([MEDIA-INS] says "created after July 2, 2024"; minor off-by-one between pages).
- Breakdowns on media: only `profile_activity` (`action_type`) and story `navigation`; no REELS breakdown. 
- ❌ **Retention curve / watch-time-by-second**: not documented anywhere. ❌ **Traffic source** breakdown for a reel (Reels tab, profile, explore...): not documented for media insights. ❌ Follower gain per reel: no `follows` metric for REELS (only FEED/STORY), so per-reel follower attribution is ❓/unavailable.
- Latency: data may lag up to **48 hours**; retention of metrics up to 2 years; missing data returns an empty set (not 0); album children have no insights ([MEDIA-INS]).
- Doc inconsistency: `period` is listed with several values but the response section says media period is fixed to `lifetime` ([MEDIA-INS]).
- Insights webhooks not supported with Instagram Login ([MEDIA-INS]): reelay must poll (e.g. at 1h/24h/48h/7d after publish).
- Media fields (non-insight) useful with Instagram Login: `like_count`, `comments_count`, `permalink`, `timestamp`, `thumbnail_url`, `media_url`, `is_shared_to_feed`, `is_ai_generated`, `media_audio_type`; `view_count` is Business Discovery only; `saved_count`, `shares_count`, `reposts_count`, `total_*` are FB Login only ([MEDIA]). Since 2026-07-30 `media_url` may be absent for videos with copyrighted/licensed audio (still HTTP 200; fall back to `permalink`/`thumbnail_url`) ([CHANGELOG], [MEDIA]).

### 7.2 Account insights: `GET /{ig-user-id}/insights` [USER-INS]

Instagram Login scopes: `instagram_business_basic` + `instagram_business_manage_insights`.

| Metric | Period | Breakdown | Type |
|---|---|---|---|
| `reach` | day | `media_product_type`, `follow_type` | total_value, time_series |
| `views` | day | `follower_type`(sic, vs `follow_type`), `media_product_type` | total_value only |
| `accounts_engaged` | day | none | total_value |
| `likes`, `comments`, `saves`, `shares`, `total_interactions` | day | `media_product_type` | total_value |
| `replies`, `reposts` | day | none | total_value |
| `follows_and_unfollows` | day | `follow_type` | total_value; needs >=100 followers |
| `profile_links_taps` | day | `contact_button_type` | total_value |
| `follower_demographics` | lifetime | `age`, `city`, `country`, `gender`; `timeframe` | needs >=100 followers; top 45 entries |
| `engaged_audience_demographics` | lifetime | same | needs >=100 engagements |
| `impressions` | day | | **deprecated** (all versions 2025-04-21; replaced by `views`) |

- `metric_type` = `total_value` (breakdowns allowed) or `time_series` (no breakdowns). Default lookback 24 h when `since`/`until` omitted; max range: ❓ not stated. Latency up to 48 h.
- `follower_count` (daily new followers) and `online_followers` are mentioned in the Limitations (unavailable below 100 followers; `online_followers` only last 30 days) but are absent from the metrics table: ⚠️ presumably still available, verify live. Total followers: IG User field `followers_count`.
- Demographic timeframes: only `this_month` and `this_week` valid from v20.0 ([USER-INS]).
- Reels-specific account-level view: `views`/`reach` with `breakdown=media_product_type` value `REEL` gives account-wide reels totals only.

---

## 8. Comments

Sources: [COMMENTS-GUIDE], [COMMENTS-REF], [WH-SETUP], [WH-FIELDS].

- Read: `GET /{media-id}/comments` (Instagram Login host graph.instagram.com). Default fields `id`, `text`, `timestamp`; other fields (e.g. `from`, `username`, `like_count`, `replies`) via `fields=`: `replies` expansion documented; `from` documented only for `/ordered_comments` (FB Login). Full field list: ❓ (comment node reference not fetched).
- Pagination: max 50 per query, newest first, cursor `after`; `limit` documented for ordered_comments; cannot filter by timestamp; only top-level unless `replies` is expanded ([COMMENTS-REF]).
- `GET /{comment-id}/replies`; reply: `POST /{comment-id}/replies` with `message` (returns new comment `id`); top-level comment: `POST /{media-id}/comments?message=` (not for live video) ([COMMENTS-GUIDE], [COMMENTS-REF]).
- Hide/unhide: `POST /{comment-id}` (hide parameter name not shown in the pages read; commonly `hide=true`: ❓ verify). Delete: `DELETE /{comment-id}`. Toggle comments on a post: `POST /{media-id}?comment_enabled=true|false` ([MEDIA]). Request detail for hide/delete is not on the guide page.
- Permission: `instagram_business_manage_comments` (+ `instagram_business_basic`). Meta "strongly recommends using webhooks to prevent rate limiting" ([COMMENTS-GUIDE]).
- Collaborator media: readable, not moderatable ([COMMENTS-GUIDE]).

### Webhooks for comments

- Fields: `comments`, `live_comments`; `mentions` arrive inside `comments` for Instagram Login ([WH-FIELDS]). Messaging fields: `messages`, `message_reactions`, `messaging_postbacks`, `messaging_optins`, `messaging_referral`, `messaging_seen`, `messaging_handover`, `standby`, `message_echoes` ([WH-FIELDS]); `story_insights` not supported with Instagram Login.
- Requirements ([WH-SETUP]): app must be **Live**; **Advanced Access** for `comments`/`live_comments`; business verification for production; the media-owning account must be **public** (private accounts get no comment/mention notifications); **HTTPS** endpoint with a valid certificate ("Self-signed certificates are not supported"), handling GET verification (`hub.mode`, `hub.verify_token`, `hub.challenge`) and POST events; no per-account field selection.
- Per-account enable: `POST https://graph.instagram.com/v27.0/<IG_ID or me>/subscribed_apps?subscribed_fields=comments,live_comments,messages&access_token=<IG user token>` -> `{"success": true}` ([WH-SETUP]).
- Payload (Instagram Login): `id`, `from` (id, username), `text`, `media` (`id`, `media_product_type`) ([COMMENTS-GUIDE]). Webhooks have no historical store: persist events ([WH]).
- Consequence for reelay: a local/self-hosted install without a public HTTPS URL, or without Advanced Access, must **poll** `GET /{media-id}/comments`.

---

## 9. Private replies (comment to DM)

Source: [PRIV], [MSG], [MSG-START], [RATE].

- Endpoint: `POST https://graph.instagram.com/<VERSION>/<IG_ID>/messages` (or `/me/messages`) body `{"recipient":{"comment_id":"<COMMENT_ID>"},"message":{"text":"..."}}`; response `recipient_id`, `message_id` ([PRIV]).
- ✅ Window: **within 7 days of comment creation**; exception: Instagram Live comments, only while the broadcast runs ([PRIV]).
- ✅ **One** message per commenter via private reply ("Only one message can be sent to the commenter"); follow-ups only if the recipient replies, then within 24 h of their response ([PRIV]). Error code for a second attempt (2534014): third-party only, ❓ official.
- Delivery: Inbox if the recipient follows the account, Requests folder otherwise; a link to the commented post is included automatically ([PRIV]). Supported content: posts, reels, stories, Live, ad posts.
- Permissions (Instagram Login): `instagram_business_basic` + `instagram_business_manage_comments` per [PRIV]; the Messaging API page lists `instagram_business_manage_messages` ([MSG]). The private-reply page lists a messaging scope only for Unified Login (`instagram_manage_messages`). ⚠️ Request `instagram_business_manage_messages` too if you also want regular DMs.
- Webhooks to subscribe: `comments`, `live_comments` ([PRIV]).
- "Allow access to messages": ✅ per [MSG-START], professional accounts must enable it under Instagram Settings > Messages and story replies > Message controls > Connected tools > "Allow access to messages" to manage messages via API. [PRIV] itself does not mention it; whether private replies strictly require it: ❓ (treat as required).
- Standard messaging: a user must message first; most user actions open a 24 h window (up to 7 days after a Click-to-Direct ad first message); the Human Agent tag extends to 7 days (tag syntax not shown on the page) ([MSG]). Send API content limits: text max 1000 bytes UTF-8, images up to 10 (png/jpeg, 8 MB), audio/video/PDF 25 MB ([MSG]). Requests-folder threads inactive over 30 days are not returned. Group messaging unsupported.
- Rate limits: private replies on post/reel comments **750/hour**, on Live comments 100/s ([RATE], [OVERVIEW]).

---

## 10. Rate limits

[RATE], [OVERVIEW]:
- Instagram endpoints use **Business Use Case (BUC)** limits: `Calls within 24 hours = 4800 * Number of Impressions` (impressions = times the account's content entered someone's screen in the last 24 h), counted per app + app-user pair over a rolling 24 h window. Messaging excluded. Business Discovery and Hashtag Search use Platform Rate Limits instead.
- Header `X-Business-Use-Case-Usage` (JSON keyed by business id; up to 32 objects): `type` (e.g. `instagram`), `call_count` (percent, rolling one hour per this page), `total_cputime`, `total_time` (percent; throttling can start at 100), `estimated_time_to_regain_access` (minutes). Note the page says one hour for `call_count` while the formula says 24 h: documented inconsistency.
- `X-App-Usage` (`call_count`, `total_cputime`, `total_time`) belongs to Platform limits (Business Discovery, Hashtag Search). Errors: BUC `80002`; Platform `4` (app), `17` (user), `613` (custom).
- Block duration: not fixed; read `estimated_time_to_regain_access`. Continuing to call while blocked prolongs the block ([RATE]).
- Messaging: Conversations API 2 calls/s; Private Replies 100/s (Live) and 750/hour (posts/reels); Send API 100/s text/links/reactions/stickers, 10/s audio/video ([RATE]).
- Content publishing: separate quota (section 3.6). Containers: 400/24 h.
- Practical note: low-impression accounts get a small call budget (4800 x impressions), so keep polling modest.

---

## 11. Other points for a scheduler/analytics tool

- **Delete post**: `DELETE /{ig-media-id}` added 2025-12-03; requires `instagram_basic` + `instagram_manage_contents`; supports non-ad posts, Stories, Reels, whole carousels (not individual children); **Facebook Login only**; unsupported types give subcode 2207073 ([MEDIA], [CHANGELOG], [BLOG-DEC25]). With Instagram Login: ❌ not available.
- **Edit caption**: ❓ not documented; the only documented media update is `comment_enabled` ([MEDIA]).
- **Draft / inbox upload (send to Instagram app for manual finishing)**: ❓ not documented. No draft/inbox parameter appears in any page read.
- Trial reels management/graduation via API: ❓ (only creation).
- Other recent additions: Like/Unlike API (`instagram_manage_engagement`, 2026-04-22), Collaborative Media API and collab invites (FB Login), paid partnership label (FB Login), `reposts` metrics ([CHANGELOG]).
- Poll sticker and comment prompt (`poll_attachment`, `is_comment_prompt_used`): FB Login only ([USER-MEDIA]).
- Media list: `GET /{ig-user-id}/media` / `/me/media` (not fetched in this pass: ❓ page size details). Only professional account media; live video readable only while live ([MEDIA]).
- v1.0 endpoints deprecated 2025-05-20 ([CHANGELOG]). Only professional (Business/Creator) accounts supported.
- Meta's docs are being reorganized (`/docs/` vs `/documentation/`); some old URLs 404.

---

## 12. Capability table

Scope column uses Instagram Login scope names (graph.instagram.com).

| Capability | Supported? | Scope | Notes | Source |
|---|---|---|---|---|
| Publish reel | ✅ | `instagram_business_content_publish` | `POST /{id}/media` `media_type=REELS` + `video_url` (public URL), poll `status_code`, then `media_publish`. 3 s-15 min, 300 MB, H.264/HEVC, AAC. Params `cover_url`, `thumb_offset`, `share_to_feed`, `audio_name`, `location_id`, `user_tags` | [USER-MEDIA], [IGL-PUBLISH] |
| Resumable upload (rupload) | ❌ on Instagram Login | n/a | FB Login / Unified Login only | [IGL-PUBLISH] |
| Publish carousel | ✅ | same | up to 20 children, images/videos mixed, no reels as children, caption on parent only | [IGL-PUBLISH], [USER-MEDIA] |
| Trial reel | ✅ (create only) | same | `trial_params={"graduation_strategy":"MANUAL"|"SS_PERFORMANCE"}`, REELS only; graduation API ❓ | [USER-MEDIA], [CHANGELOG] |
| AI label | ✅ | same | `is_ai_generated=true` (since 2026-06-22), parent only for carousels | [CHANGELOG], [USER-MEDIA] |
| Native schedule | ❌/❓ not documented | n/a | schedule in reelay; container valid 24 h | [IGL-PUBLISH], [USER-MEDIA] |
| Publish quota | ✅ read | same | `GET /{id}/content_publishing_limit` (`quota_usage`, `config.quota_total` = 50 per docs; page also says 100) | [LIMIT], [IGL-PUBLISH] |
| Metrics (reel) | ✅ | `instagram_business_manage_insights` | `views`, `reach`, `likes`, `comments`, `shares`, `saved`, `reposts`, `total_interactions`, `ig_reels_avg_watch_time`, `ig_reels_video_view_total_time`, `reels_skip_rate`, `crossposted_views`, `facebook_views`; <=48 h lag; `plays`/`impressions` deprecated | [MEDIA-INS], [CHANGELOG] |
| Account metrics | ✅ | same | `reach`, `views`, `accounts_engaged`, `follows_and_unfollows`, demographics (>=100 followers), `follower_count` ⚠️ | [USER-INS] |
| Retention curve | ❌ not documented | n/a | only avg watch time, total time, skip rate (3 s) | [MEDIA-INS] |
| Traffic sources (per media) | ❌ not documented | n/a | account-level breakdown by `media_product_type`/`follow_type` only | [USER-INS], [MEDIA-INS] |
| Follower gain per media | ❌ for reels | n/a | `follows` only FEED/STORY; account-level `follows_and_unfollows` | [MEDIA-INS], [USER-INS] |
| Read comments | ✅ | `instagram_business_manage_comments` | `GET /{media-id}/comments`, 50 per page, cursor `after`, newest first, no timestamp filter | [COMMENTS-REF] |
| Public reply | ✅ | same | `POST /{comment-id}/replies` `message` | [COMMENTS-GUIDE] |
| Hide / delete comment / disable comments | ✅ | same | `POST /{comment-id}` (hide), `DELETE /{comment-id}`, `POST /{media-id}?comment_enabled=` | [COMMENTS-GUIDE], [MEDIA] |
| Private reply DM | ✅ | `instagram_business_manage_comments` (+ `manage_messages` for DMs) | `POST /{ig-id}/messages` `recipient.comment_id`; 7 days; one message; 750/h; "Allow access to messages" toggle | [PRIV], [MSG-START], [RATE] |
| Follow-up DMs | ⚠️ | `instagram_business_manage_messages` | only after user replies, 24 h window (Human Agent 7 days) | [MSG], [PRIV] |
| Inbox / draft upload | ❓ not documented | n/a | no draft parameter found | n/a |
| Webhooks | ⚠️ | `instagram_business_manage_comments` / `_messages` | `comments`, `live_comments`, messaging fields; needs Live app, Advanced Access (App Review + Business Verification), public HTTPS, public account; no insights webhooks on Instagram Login | [WH-SETUP], [WH-FIELDS] |
| Delete post | ❌ on Instagram Login (✅ FB Login) | `instagram_manage_contents` | `DELETE /{ig-media-id}` | [MEDIA], [CHANGELOG] |
| Edit caption | ❓ not documented | n/a | only `comment_enabled` update documented | [MEDIA] |
| Collaborators / location / partnership label | ⚠️ | n/a | `collaborators` (<=3), `location_id` need FB-world pieces; partnership label FB Login only | [USER-MEDIA], [OVERVIEW] |
| Rate limits | n/a | n/a | BUC `4800 x impressions` / 24 h, header `X-Business-Use-Case-Usage`, error 80002 | [RATE], [OVERVIEW] |
