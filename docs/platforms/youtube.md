# YouTube (Data API v3 + Analytics API) - research notes for reelay

Research date: 2026-12-12. Official Google docs only (fetched raw pages, not memory).
Legend: ✅ confirmed / ❌ refuted / ⚠️ partially / ❓ not documented.
"Not documented" means the official docs are silent; nothing is guessed.

Source shorthand (all URLs are real pages that were fetched):
- [REV] https://developers.google.com/youtube/v3/revision_history (Data API revision history; canonical copy: https://developers.google.com/youtube/data/revision_history)
- [QUOTA] https://developers.google.com/youtube/data/determine_quota_cost (the /v3/determine_quota_cost URL redirects here)
- [QA] https://developers.google.com/youtube/data/guides/quota_and_compliance_audits
- [VINS] https://developers.google.com/youtube/v3/docs/videos/insert
- [VRES] https://developers.google.com/youtube/v3/docs/videos (Video resource)
- [VUPD] https://developers.google.com/youtube/v3/docs/videos/update
- [VDEL] https://developers.google.com/youtube/v3/docs/videos/delete
- [VLIST] https://developers.google.com/youtube/v3/docs/videos/list
- [BATCH] https://developers.google.com/youtube/v3/docs/videos/batchGetStats
- [THUMB] https://developers.google.com/youtube/v3/docs/thumbnails/set
- [CTL] https://developers.google.com/youtube/v3/docs/commentThreads/list
- [CTI] https://developers.google.com/youtube/v3/docs/commentThreads/insert
- [CINS] https://developers.google.com/youtube/v3/docs/comments/insert
- [CRES] https://developers.google.com/youtube/v3/docs/comments
- [RESUME] https://developers.google.com/youtube/v3/guides/using_resumable_upload_protocol
- [PUSH] https://developers.google.com/youtube/v3/guides/push_notifications
- [AREV] https://developers.google.com/youtube/analytics/revision_history
- [AMET] https://developers.google.com/youtube/analytics/metrics
- [ADIM] https://developers.google.com/youtube/analytics/dimensions
- [AREP] https://developers.google.com/youtube/analytics/channel_reports
- [AMODEL] https://developers.google.com/youtube/analytics/data_model
- [AQUERY] https://developers.google.com/youtube/analytics/reference/reports/query
- [SCOPES] https://developers.google.com/identity/protocols/oauth2/scopes
- [OAUTH] https://developers.google.com/identity/protocols/oauth2
- [AUD] https://support.google.com/cloud/answer/15549945 (Google Auth Platform: Manage App Audience)
- [VERIF] https://developers.google.com/identity/protocols/oauth2/production-readiness/sensitive-scope-verification
- [SHORTS-HELP] https://support.google.com/youtube/answer/15424877 (Understand three-minute YouTube Shorts)
- [FORM] https://support.google.com/youtube/contact/yt_api_form (Audit and Quota Extension Form)

---------------------------------------------------------------------------------------------------

## 0. Headline verdicts on the brief hypotheses

1. "videos.insert costs ~1,600 units of a 10,000/day quota": ❌ REFUTED (outdated).
   - Dec 4, 2025: docs and Quota Calculator changed the upload cost "from approximately 1600 units to approximately 100 units" [REV].
   - June 1, 2026: `videos.insert` moved to its own quota bucket. Current doc: "uses the dedicated Video Uploads quota bucket (1 unit per call, with default limits of 100 uploads per day and 100 per minute per project)" [VINS]. Default allocation per project: "100 `search.list` calls, 100 `videos.insert` calls, and 10,000 units per day combined for all other endpoints" [QUOTA][QA].
   - So the real default ceiling is 100 uploads/day/project (and 100/min), independent of the 10,000-unit pool.
2. Retention curve via `elapsedVideoTimeRatio` + `audienceWatchRatio` / `relativeRetentionPerformance`: ✅ CONFIRMED for the API shape (details in section 4.3). ⚠️ Works for Shorts: ❓ not documented (no Shorts-specific statement in the report definition). ❓ minimum-views threshold: not published ("The actual thresholds ... are not published" [AMODEL]).
3. Shorts are regular uploads (vertical, up to 3 min): ✅ CONFIRMED for the rule (square or vertical aspect ratio, up to 3 minutes, uploaded on/after Oct 15, 2024 [SHORTS-HELP]). ❌ There is no Data API field to declare "this is a Short" at upload time (none in the Video resource [VRES]); classification is by YouTube from duration and aspect ratio. The only Shorts-specific API surface found: `thumbnails.set` supports Shorts, `thumbnails.shortsAspectRatio` property (Nov 3, 2026 [REV]), Analytics `creatorContentType==SHORTS` and `insightTrafficSourceType` Shorts values [ADIM].
4. Bonus finding: the July 28, 2020 rule "unverified API projects created after that date are locked to private" is ❌ NO LONGER CURRENT. Reversed on Nov 2, 2026 [REV] (section 1.5).

---------------------------------------------------------------------------------------------------

## 1. OAuth 2.0 and app verification

### 1.1 Flow
- Web-server flow (authorization code) with `access_type=offline` returns a refresh token on first exchange; `access_type` is `online` (default) or `offline` [https://developers.google.com/youtube/v3/guides/auth/server-side-web-apps].
- Refresh token stays valid "until the user revokes access or the refresh token expires"; if lost, user must re-consent; `prompt=consent` forces a new one [same page]. `invalid_grant` = expired/invalidated token (also deleted/disabled account) [same page].
- Users may grant only some scopes; the app must check the granted `scope` in the response [same page].
- Redirect URIs: HTTPS required except localhost; exact match including trailing slash [same page].
- Refresh-token limit: "100 refresh tokens per Google Account per OAuth 2.0 client ID"; oldest is silently invalidated beyond that [OAUTH].
- Insert/update/delete methods always require user authorization [https://developers.google.com/youtube/v3/getting-started].

### 1.2 Scopes (names verbatim from [SCOPES])
| Scope | Description (Google) | Needed for |
|---|---|---|
| `https://www.googleapis.com/auth/youtube.upload` | "Manage your YouTube videos" | `videos.insert`, `thumbnails.set` (both accept it [VINS][THUMB]) |
| `https://www.googleapis.com/auth/youtube.readonly` | "View your YouTube account" | `videos.list`, `videos.getRating` (since Sep 1, 2026 [REV]), and now REQUIRED for Analytics `reports.query` [AQUERY] |
| `https://www.googleapis.com/auth/yt-analytics.readonly` | "View YouTube Analytics reports for your YouTube content" | Analytics user-activity metrics [AQUERY] |
| `https://www.googleapis.com/auth/yt-analytics-monetary.readonly` | monetary + non-monetary reports | revenue metrics only; not needed for reelay |
| `https://www.googleapis.com/auth/youtube.force-ssl` | "See, edit, and permanently delete your YouTube videos, ratings, comments and captions" | `commentThreads.insert`, `comments.insert` (only scope listed for both [CTI][CINS]); also accepted for videos.insert/update/delete, thumbnails.set |
| `https://www.googleapis.com/auth/youtube` | "Manage your YouTube account" | broad alternative for most write methods |

- Analytics: "API requests to this method now require access to the https://www.googleapis.com/auth/youtube.readonly scope" [AQUERY]. So an Analytics call needs BOTH `yt-analytics.readonly` and `youtube.readonly` (the AQUERY scope table lists `yt-analytics.readonly`, `yt-analytics-monetary.readonly`, `youtube`; the readonly requirement is the page's "Important" note). ⚠️ Whether `yt-analytics.readonly` alone is still enough is not stated explicitly; request both.
- `commentThreads.list`: docs list only `youtube.force-ssl` as the authorized scope, but public comments (`moderationStatus=published` on public videos) "can use an API key without OAuth 2.0 authorization" [CTL]. Held-for-review comments, members-only videos, and unlisted-video comments via `allThreadsRelatedToChannelId` need OAuth [CTL].
- Minimal reelay scope set: `youtube.upload` + `youtube.readonly` + `yt-analytics.readonly` (+ `youtube.force-ssl` only if comments are read with OAuth or replied to).
- Sensitive/restricted classification of these scopes: ❓ not shown on the scopes page [SCOPES]; the verification page just says to check each API's own docs [VERIF]. Delete of a YouTube video is cited as an example of a sensitive operation [VERIF].

### 1.3 Publishing status, test users, 7-day expiry
- "Testing" status (External user type): up to 100 test users; "Authorizations by a test user will expire seven days from the time of consent. If your OAuth client requests an offline access type and receives a refresh token, that token will also expire." [AUD]. Same fact in [OAUTH] ("refresh token expiring in 7 days ... unless the only OAuth scopes requested are a subset of name, email address, and user profile"). ✅ confirmed.
- "In production" without verification: Google shows the "Unverified app" warning for sensitive/restricted scopes; user cap: "100 new users in total, after the app presents the unverified app screen" [https://support.google.com/cloud/answer/13463073 (fetched), same text in [AUD]]. ✅ confirmed (cap is lifetime new users, not per day).
- Verification is not required for apps with user type Personal or Internal, or while publishing status is Testing [AUD].
- **Personal mode** (highly relevant for a self-hosted open-source tool): "Personal mode apps do not require OAuth app verification, are not subject to the OAuth user cap or 7-day test user token expiration, and do not display the unverified app screen." Only the creator's own Google Account can authorize (others get `client_user_mismatch`). It is a one-time choice at project creation and cannot be changed afterwards [AUD]. ⚠️ Whether a Personal-mode project can use YouTube scopes against a Brand Account channel owned by the creator: not documented on that page (Testing section says a Brand Account may authorize if the test user manages it; Personal not stated).
- Verification process requires an unlisted demo video on YouTube Studio showing the OAuth grant flow, etc. [VERIF]. Verification review time: ❓ not documented.

### 1.4 YouTube API Services audit / quota extension
- Default allocation then extra quota: "If you would like to request additional quota beyond the default allocation, you must first complete an audit to show that your project is in compliance with the YouTube API Services Terms of Service" [QA].
- Process: submit the "YouTube API Services - Audit and Quota Extension Form" [FORM]; a team member contacts you [QA]. Within 12 months of a passed audit, the same form is used for an extra quota extension [QA]. Since June 1, 2026, extra `search.list` / `videos.insert` quota is requested per method via the Quota Extension Form [REV].
- Turnaround time: ❓ not documented in official docs.
- Policies on derived metrics / data storage (audited developers with analytics use cases, via the extension form, from June 1, 2026): mentioned by a search snippet only; not verified on a fetched official page, treat as ❓.
- [AMODEL]: apps "must either delete or refresh stored resource metadata from the YouTube Data API every 30 days" (Analytics data model best practice).

### 1.5 Private-upload lock for unverified projects (the 2020 rule)
- History: July 28, 2020: "All videos uploaded using the videos.insert endpoint from unverified API projects created after 28 July 2020 will be restricted to private viewing mode. To lift this restriction, each project must undergo an audit" [REV].
- CURRENT (Nov 2, 2026): "Videos uploaded through the videos.insert method from unverified API projects are no longer restricted to private viewing mode. This change reverses the policy announced on July 28, 2020" [REV]. Confirmed in [VRES] ("Videos uploaded from unverified API projects are not restricted to private viewing mode"), [QA] ("you don't need an audit to upload public or unlisted videos within your default quota"), and [https://developers.google.com/youtube/v3/guides/uploading_a_video] ("You don't need an API Compliance Audit to upload public or unlisted videos").
- Caveat: "Certain uploads might default to `private` based on creator account settings, as explained in the YouTube Help Center" [REV]. The exact account settings: ❓ not documented in the API docs.
- Therefore: no lift procedure is needed any more; the audit is only for quota beyond 100 uploads/day etc. (Third-party articles written before Nov 2026 saying "audit required for public uploads" are outdated.)
- Related: for forced-private videos, `videos.update` on `status` must resend the current `privacyStatus` or you get `403 forbiddenPrivacySetting` [VUPD].

---------------------------------------------------------------------------------------------------

## 2. Upload (`videos.insert`)

### 2.1 Endpoint and protocol
- Upload URI: `POST https://youtube.googleapis.com/upload/youtube/v3/videos`; metadata-only requests "fail with 400 badRequest" [VINS].
- Max file size 256 GiB; MIME `video/*` or `application/octet-stream` [VINS].
- Resumable protocol [RESUME]:
  1. `POST https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status` with JSON Video resource body; headers `Authorization`, `Content-Type: application/json; charset=UTF-8`, `X-Upload-Content-Length`, `X-Upload-Content-Type`.
  2. Response `200 OK` with `Location` header = resumable session URI.
  3. `PUT` the bytes to that URI (single request, or chunks).
  4. Interrupted: `PUT` with `Content-Range: bytes */TOTAL` to query; `308 Resume Incomplete` with `Range: bytes=0-N` header (indexed from 0), then resume from the next byte.
  - Chunks must be multiples of 256 KB (except the last) and equal size [RESUME].
  - Retry on 500/502/503/504 with exponential backoff (sample uses max 10 retries) [https://developers.google.com/youtube/v3/guides/uploading_a_video].
  - Session URI lifetime: ❓ not found in the fetched text.
- Required `part`: lists `snippet`, `status`, etc.; "Any part included in the body must also be listed in `part`"; writable parts: `brandPartner`, `localizations`, `paidProductPlacementDetails`, `recordingDetails`, `snippet`, `status` [VINS]. No property is mandatory; `status.privacyStatus` defaults to `public`; `snippet.title` falls back to `Slug` header or "unknown" [VINS].
- After upload, processing is asynchronous: `status.uploadStatus` (`uploaded`, `processed`, `failed`, `rejected`, `deleted`) [VRES]; `processingDetails.processingStatus` (`succeeded`) is what thumbnails.set waits for on Shorts [THUMB]. `processingDetails` is owner-only in `videos.list` [VLIST].

### 2.2 Status fields (from [VRES])
- `status.privacyStatus`: `public` | `unlisted` | `private`; default `public` on insert.
- `status.publishAt` (ISO 8601): "It can be set only if the video's privacy status is `private` and the video has never been published." ✅ native scheduling confirmed. On `videos.update` you must also send `privacyStatus: private` even if already private. "Scheduling a time in the past publishes the video immediately." Timezone/granularity limits: ❓ not documented.
- `status.containsSyntheticMedia` (boolean): "allows the channel owner to disclose that a video contains realistic Altered or Synthetic (A/S) content (echoed in write responses, not returned by `videos.list`)" [VRES]. Introduced Oct 30, 2024 [REV]. ✅ exact name confirmed. Writable on insert and update; omitting it on update preserves the existing value [VUPD]. Note: since it is not returned by `videos.list`, reelay cannot read back the flag; it must store its own record.
- `status.selfDeclaredMadeForKids` (boolean): "allows the channel owner to designate the video as child-directed"; on list it is returned only to the authorized owner. `status.madeForKids` is output only [VRES]. Since Oct 15, 2026 both are only updated if specified in the request and not overridden if omitted [REV]. Whether the API rejects/blocks publishing when unset: ❓ not documented on these pages (a dedicated guide "Find MadeForKids video status" exists in the nav, not fetched).
- `status.license` (`youtube` | `creativeCommon`), `status.embeddable`, `status.publicStatsViewable`: default true at upload; on `videos.update` omitting `embeddable`/`publicStatsViewable` resets them to `false` and `license` resets to `youtube` [VRES][VUPD]. reelay must always resend these when updating `status`.
- `paidProductPlacementDetails.hasPaidProductPlacement`: since Nov 16, 2026 no longer defaults to `false`; omit = not declared; send `false` explicitly to declare none [REV]. Relevant for disclosure of sponsored posts.
- `brandPartner` part (Jul 7, 2026) for brand-partner links [REV].

### 2.3 notifySubscribers
- Query param `notifySubscribers` (boolean) on `videos.insert`, default `true`; `false` suppresses subscriber notifications [VINS]. ✅

### 2.4 Thumbnails
- `thumbnails.set` "Uploads a custom video thumbnail to YouTube and sets it for a video, including YouTube Shorts"; for a Short call it only after processing finishes (`processingDetails.processingStatus == succeeded`) or the thumbnail may not apply [THUMB]. Shorts support added Nov 3, 2026 [REV] (before that, ❓ not supported).
- Max size 50 MiB (2 MiB for Movies category), `image/jpeg`, `image/png`, `application/octet-stream`; raw binary to `POST https://youtube.googleapis.com/upload/youtube/v3/thumbnails/set?videoId=...` [THUMB]; 2 MB to 50 MB raised Sep 14, 2026 [REV].
- Scopes: `youtube`, `youtubepartner`, `youtube.force-ssl`, `youtube.upload` [THUMB]. Cost 50 units [QUOTA].
- Practical caveat (from the Shorts feed UX, not documented here): whether a custom thumbnail is visible in the Shorts feed vs only on channel/search surfaces is ❓ not documented.

### 2.5 How YouTube classifies a Short
- "Any videos uploaded on or after [Oct 15, 2024] with a square or vertical aspect ratio up to three minutes in length will be categorized as Shorts" [SHORTS-HELP]. Before that date videos stayed long-form. Official Artist Channels: same rule from Dec 8, 2025 [SHORTS-HELP]. To avoid being a Short use wider aspect ratio like 16:9 [SHORTS-HELP].
- Help page "Upload YouTube Shorts": "Up to 3 minutes. With a square or vertical aspect ratio" (https://support.google.com/youtube/answer/12779649).
- API: no `isShort` field, no `#Shorts` requirement documented in the API docs. ❓ Whether the `#Shorts` tag/title hashtag still influences classification: not documented in the pages read. Detect after the fact via Analytics `creatorContentType==SHORTS` (dimension value `SHORTS`, "The viewed content was a YouTube Short", data from Jan 1, 2019 [ADIM]) or by checking duration + dimensions (`videos.list` `contentDetails.duration`, `fileDetails` owner-only).
- Resolution/codec/bitrate requirements for Shorts: ❓ not in API docs.

---------------------------------------------------------------------------------------------------

## 3. Quota

Default (new projects): "100 `search.list` calls, 100 `videos.insert` calls, and 10,000 units per day combined for all other endpoints"; daily reset at midnight Pacific Time; invalid requests cost at least 1 [QUOTA][QA].

| Method | Cost | Source |
|---|---|---|
| `videos.insert` | separate bucket: 1 per call, 100/day and 100/min default | [VINS][QUOTA] |
| `search.list` | separate bucket: 1 per call, 100/day | [QUOTA] |
| `videos.list` | 1 | [QUOTA] |
| `videos:batchGetStats` (new, Jun 3, 2026) | 1, own bucket, 10,000 calls/day, 600/min; up to 50 ids; parts `contentDetails,id,snippet,statistics`; API key ok for public videos; accepts `youtube.readonly` | [BATCH][REV] |
| `videos.update` / `videos.delete` | 50 each | [QUOTA] |
| `commentThreads.list` / `comments.list` | 1 each | [QUOTA] |
| `commentThreads.insert` / `comments.insert` (reply) | 50 each | [QUOTA] |
| `comments.update` / `setModerationStatus` / `delete` | 50 each | [QUOTA] |
| `thumbnails.set` | 50 | [QUOTA] |
| `channels.list` | 1 | [QUOTA] |
| `playlistItems.list` | 1 | [QUOTA] |

- Consequence for reelay: the 10,000-unit pool is dominated by writes at 50 units (200 writes/day) and reads at 1 unit. A scheduler doing 1 upload + 1 thumbnail + 1 update per Short costs 1 (upload bucket) + 100 units. Polling stats with `videos.list` for 50 ids = 1 unit per page.
- Pagination: each additional page costs again [QUOTA].
- Analytics API quota: "Each API request that you make counts as one unit of your API usage quota. Quota limits are visible on the Quotas panel in the Google Cloud console" [AMODEL]. The default numeric daily limit: ❓ not documented. (The Reporting API page also states "The API server evaluates each query to determine its quota cost" in a generic way, not numeric.)
- Quota Calculator exists in the docs navigation (https://developers.google.com/youtube/v3/determine_quota_cost link in nav); [REV] says it was updated Dec 4, 2025; the 1,600-unit figure appears only in old revision-history entries.

---------------------------------------------------------------------------------------------------

## 4. Metrics

### 4.1 Data API (near real-time)
- `videos.list?part=statistics`: `viewCount`, `likeCount`, `commentCount` (strings), `favoriteCount` (always 0 since Aug 28, 2015), `dislikeCount` made private [VRES]. 1 unit [QUOTA]. Public videos work with an API key; OAuth for private videos, owner-only parts (`fileDetails`, `processingDetails`, `suggestions`) [VLIST].
- Scheduled/private videos: statistics are returned for owner-authorized requests; ❓ exact behavior for private videos not documented.
- `viewCount` semantics (all formats incl. Shorts): "counts views the moment a video begins to play (includes autoplay, hold the pointer over, and click/tap to play)" [VRES]. See 4.5.
- `videos:batchGetStats` returns the same 3 counters for up to 50 ids [BATCH].
- Analytics docs themselves recommend `videos.list` when you need real-time per-video counts [AMODEL].

### 4.2 Analytics API v2 (`GET https://youtubeanalytics.googleapis.com/v2/reports`)
- `ids=channel==MINE` (or `channel==CHANNEL_ID`), `startDate`, `endDate`, `metrics`, optional `dimensions`, `filters`, `sort`, `maxResults` [AQUERY].
- Latency: "Data processing typically introduces a latency of 48 to 72 hours"; `endDate` only includes the last fully processed day [AMODEL]. ✅ So Analytics cannot give same-day numbers; use Data API for fresh counters.
- Low-traffic suppression: "a report might not contain all (or any) of your data" when thresholds not met; "The actual thresholds ... are not published" [AMODEL].
- Per-video basic stats report ("Basic user activity statistics"): dimensions none; filters `video` (0 or 1), `country`, `continent`, `subContinent`, `group`; metrics include `engagedViews`, `views`, `redViews`, `comments`, `likes`, `dislikes`, `shares`, `estimatedMinutesWatched`, `averageViewDuration`, `averageViewPercentage`, `subscribersGained`, `subscribersLost`, `videosAddedToPlaylists`, `videosRemovedFromPlaylists`, card/annotation metrics, plus revenue metrics (need monetary scope) [AREP]. Add dimension `video` (via a "top videos" style report) for per-video rows; "top videos" reports need `maxResults <= 200` [AREP].
- Core metrics (subject to deprecation policy): `annotationClickThroughRate, annotationCloseRate, averageViewDuration, comments, dislikes, engagedViews, estimatedMinutesWatched, estimatedRevenue, likes, shares, subscribersGained, subscribersLost, viewerPercentage, views` [AMET]. `averageViewPercentage` is not in that core list.
- `engagedViews` (core): "The number of times the channel's videos have been viewed past the first frame, or the user clicks/taps to play." `views` "includes co-views when multiple people watch together on a television screen" [AMET].
- `averageViewPercentage`: "The average percentage of a video watched during a video playback. As of December 13, 2021, this metric excludes looping clips traffic" [AMET].
- Dimension `creatorContentType` (values `LIVE_STREAM`, `SHORTS`, `STORY`, `VIDEO_ON_DEMAND`, `UNSPECIFIED`; available from Jan 1, 2019) lets you split Shorts from long-form [ADIM]; it is an optional dimension on traffic-source and several other reports [AREP].
- Subscriber change per video: `subscribersGained` / `subscribersLost` available in the basic stats report, filterable by `video` [AREP].
- Invalid dimension/metric/filter combinations return `400 badRequest` "The query is not supported." [AREV].

### 4.3 Retention curve (verification of hypothesis 2)
Report "Audience retention" [AREP]:
- Required dimension: `elapsedVideoTimeRatio`.
- Metrics (1 or more): `audienceWatchRatio`, `relativeRetentionPerformance`, `startedWatching`, `stoppedWatching`, `totalSegmentImpressions`.
- Filters: `video` REQUIRED; optional `audienceType`, `subscribedStatus`, `youtubeProduct`. "This report does not support the ability to specify a comma-separated list of values for the video filter; the value must specify a single video ID." So one API call per video.
- Data points: "The API returns 100 data points for each video with ratio values ranging from 0.01 to 1.0 ... equally spaced"; two-minute video = one point per 1.2 s; the value is the exclusive end of the interval [ADIM]. For a 30 s Short that is a point every 0.3 s.
- `audienceWatchRatio`: "absolute ratio of viewers watching the video at the given point"; can be above 1 if segments are replayed (e.g. 1.2) [AMET]. Note: for Shorts that loop, values >1 are expected; the `averageViewPercentage` exclusion of "looping clips" does not obviously apply here: ❓ not documented.
- `relativeRetentionPerformance`: 0..1; 0 = worse than any other video of similar length, 0.5 = median, 1 = better than any other [AMET]. The comparison cohort definition ("similar length") for Shorts: ❓ not documented.
- Report introduced as "audience retention report" in the Analytics revision history [AREV] (old entry).
- Shorts: ❓ no statement either way in the report definition, the dimension doc, or the revision history; it must be tested empirically (the `youtubeProduct` filter values are CORE/GAMING/KIDS/MUSIC/UNKNOWN [ADIM]; none is "Shorts").
- Minimum-views threshold: ❓ not published (generic anonymization statement only [AMODEL]).
- Example query shape (documented parameters): `ids=channel==MINE&startDate=...&endDate=...&dimensions=elapsedVideoTimeRatio&metrics=audienceWatchRatio,relativeRetentionPerformance&filters=video==VIDEO_ID`. Date range semantics for this report (lifetime vs window): ❓ not specified.
- Segment-level `startedWatching`/`stoppedWatching` give drop-off/swipe-away points: "YouTube divides the video into 100 ... segments" [AMET].

### 4.4 Traffic sources
- Report "Traffic sources" [AREP]: required dimension `insightTrafficSourceType`; optional `creatorContentType`, `day`, `liveOrOnDemand`, `subscribedStatus`; metrics `engagedViews`, `views`, `estimatedMinutesWatched`; filters 0 or 1 of `video`/`group`, country etc. Limit: "returns an error if the product of # of queried videos X # of days in date range exceeds 50,000" [AREP].
- Detail report (`insightTrafficSourceDetail`, `maxResults <= 25`, `sort` required, filtered by a `insightTrafficSourceType`) [AREP].
- `insightTrafficSourceType` values (verbatim from [ADIM]): `ADVERTISING, ANNOTATION, CAMPAIGN_CARD, END_SCREEN, EXT_URL, HASHTAGS, LIVE_REDIRECT, NO_LINK_EMBEDDED, NO_LINK_OTHER, NOTIFICATION, PLAYLIST, PRODUCT_PAGE, PROMOTED, RELATED_VIDEO, SHORTS, SHORTS_CONTENT_LINKS, SOUND_PAGE, SUBSCRIBER, YT_CHANNEL, YT_OTHER_PAGE, YT_SEARCH, VIDEO_REMIXES, WATCH_WITH`.
  - `SHORTS` = "The viewer was referred by swiping vertically from the previous video in the Shorts viewing experience" (this is the Shorts feed traffic) ✅.
  - `SHORTS_CONTENT_LINKS` (added Dec 3, 2026 [AREV]) = "Views originated from a related video link in the Shorts player".
  - `SOUND_PAGE` = Shorts sound pivot pages; `HASHTAGS` = VOD hashtag pages or Shorts hashtag pivot pages; `VIDEO_REMIXES` = remix link in the Shorts player.
  - Related: `insightPlaybackLocationType` has `SHORTS_FEED` ("views that took place on the YouTube Shorts feed") added Nov 6, 2026 [AREV][ADIM].
- Impressions / impression click-through rate for Shorts: ❓ not found in the Analytics metrics pages read (a Nov 2026 revision note mentions an "Impression" trigger table, only for views definition; not verified as an exposed metric).

### 4.5 Shorts view counting changes (documented)
- Mar 31, 2025: "views will count the number of times your Short starts to play or replay, with no minimum watch time requirement" (affects `channels.statistics.viewCount` and `videos.statistics.viewCount`) [REV]. Analytics: new `engagedViews` metric "will reflect the previous view-counting methodology", effective Apr 30, 2025 for the Targeted Queries API [AREV].
- Aug 27, 2026: public views counted "the moment a video begins to play" for all formats (long-form, Live, Shorts). Earnings stay based on "Engaged Shorts views" and "Engaged Watch Hours"; YPP terms renamed "qualified Shorts views" / "qualified watch hours" [REV].
- Nov 16, 2026: co-views (several people on one TV) included in public `viewCount` and Analytics `views` / `estimatedMinutesWatched`; `engagedViews` excludes co-views [REV][AREV][AMET].
- Implication for reelay: store BOTH `views` and `engagedViews` (Analytics); `viewCount` (Data API) is the "started playing" number; use `engagedViews` as the closest comparable to other platforms' qualified views.
- Mid-2026 note: [REV] Aug 27 entry includes a metric table (View/Engaged View triggers); only partially read.

### 4.6 Other
- Videos whose views are deleted, etc.: aggregate vs per-item reports can disagree [AMODEL].
- `ageGroup` now includes users estimated under 18 (Mar 9, 2026) [AREV] (irrelevant unless used).

---------------------------------------------------------------------------------------------------

## 5. Comments

- Read: `commentThreads.list` (GET `/youtube/v3/commentThreads`), 1 unit; filters `videoId`, `allThreadsRelatedToChannelId`, `id` (up to 50), `postId` (approved projects only); exactly one filter; `moderationStatus` default `published`; `allThreadsRelatedToChannelId` not supported with `order=relevance` [CTL]. Public comments readable with an API key; OAuth with `youtube.force-ssl` otherwise [CTL].
- `comments.list` 1 unit [QUOTA] for replies of a thread beyond those embedded.
- Reply: `comments.insert` (POST `/youtube/v3/comments`, `part=snippet`): "Creates a reply to an existing comment"; body needs `snippet.parentId` (the parent TOP-LEVEL comment id; "unique ID of the parent top-level comment") and `snippet.textOriginal`; scope `youtube.force-ssl`; 50 units [CINS][CRES][QUOTA]. Replying to a reply: reply threads are flat (parentId must be top-level) - inferred from the `parentId` definition; not stated as an explicit prohibition.
- New top-level comment: `commentThreads.insert` with `snippet.videoId` and `snippet.topLevelComment.snippet.textOriginal` (1 to 10,000 characters after trimming); 50 units; `youtube.force-ssl` [CTI][QUOTA].
- Comments gained `snippet.imageUrl` (image/GIF attachment) on Sep 30, 2026, available to all users in Nov 2026 [REV].
- Posts (community posts) comments: pilot only, approved Cloud projects; GA planned 2027 [REV][CTI].
- Moderation: `comments.setModerationStatus`, `comments.delete` (50 units) [QUOTA]; channel discussions (channel comments) insert/retrieve removed Apr 30, 2024 [REV].
- Direct messages / private reply: ❌ no DM endpoint exists in the Data API (no such resource in the API reference nav or revision history). Strictly this is "not documented" as an absence; no YouTube DM API was found.
- Comment push notifications: ❌ none (see 6.1).

---------------------------------------------------------------------------------------------------

## 6. Everything else

### 6.1 Webhooks / push
- Only PubSubHubbub (WebSub) Atom feeds, per channel: notifies when a channel "uploads a video", "updates a video's title", or "updates a video's description"; subscribe via the Google hub with topic `https://www.youtube.com/xml/feeds/videos.xml?channel_id=CHANNEL_ID`; payload contains `<yt:videoId>` and `<yt:channelId>` [PUSH]. No notifications for comments, stats, or Short-vs-video distinction. Requires a public HTTPS callback; for a self-hosted tool, polling `videos.list` is the practical fallback.

### 6.2 Update metadata
- `videos.update` (PUT `/youtube/v3/videos`), 50 units; scopes `youtube`, `youtube.force-ssl`, `youtubepartner` (NOT `youtube.upload`) [VUPD]. `id` required; when updating `snippet`, `title` and `categoryId` are both required; omitted `description`/`tags` are CLEARED; `defaultAudioLanguage` resets to `en-US`; `embeddable`/`publicStatsViewable` reset to `false`; `license` resets to `youtube`; `privacyStatus`, `selfDeclaredMadeForKids`, `containsSyntheticMedia`, `defaultLanguage`, `recordingDate` are preserved if omitted [VUPD]. `snippet.title` update blocked while a Title Test and Compare experiment is active [VUPD]. Practical rule: read-modify-write the full `snippet`/`status`.
- Note the scope trap: a token with only `youtube.upload` cannot call `videos.update` or `videos.delete`; reelay needs `youtube.force-ssl` (or `youtube`) for edit/delete, and `youtube.upload` alone covers insert + thumbnails.

### 6.3 Delete
- `videos.delete` (DELETE `/youtube/v3/videos?id=`), 204 No Content, 50 units; scopes `youtube`, `youtubepartner`, `youtube.force-ssl` [VDEL][QUOTA].

### 6.4 Search
- `search.list` own bucket, 100/day default; don't use it to list your own uploads. Cheaper: `channels.list` (uploads playlist) + `playlistItems.list` (1 unit each) [QUOTA]; not verified in a fetched guide, standard Data API design.

### 6.5 Misc API changes to be aware of (2026)
- Co-views change Nov 16, 2026; `thumbnails.set` for Shorts + `shortsAspectRatio` Nov 3; private-lock reversal Nov 2; `hasPaidProductPlacement` default removed Nov 16; granular quota buckets Jun 1; `videos.batchGetStats` Jun 3 [REV].
- Daily quota page stays the source of truth for your project: Google Cloud Console > Quotas [QUOTA].

---------------------------------------------------------------------------------------------------

## 7. Open questions (not documented, need empirical test)
1. Does the audience-retention report return data for Shorts, and from how many views? (docs silent, threshold unpublished)
2. Behavior of `containsSyntheticMedia` on Shorts and display of the label: not covered by API docs.
3. Is `youtube.readonly` strictly required together with `yt-analytics.readonly` (docs say yes via "Important" note).
4. Which creator account settings force `private` default (refers to Help Center, not to the API docs).
5. Resumable session URI expiry; Analytics numeric default quota; quota-extension and verification turnaround.
6. Whether Personal-mode OAuth projects can authorize YouTube scopes for a Brand Account channel.
7. Whether a `#Shorts` hashtag is still used by YouTube for classification (docs only cite duration + aspect ratio).

---------------------------------------------------------------------------------------------------

## 8. Capability table

| Capability | Supported? | Scope | Quota cost | Notes | Source |
|---|---|---|---|---|---|
| Publish a Short | ✅ yes (as a regular upload: vertical/square, <= 3 min; no Short flag) | `youtube.upload` | `videos.insert`: 1 unit in own bucket; default 100/day, 100/min | Resumable upload, 256 GiB max; privacy defaults to `public`; no audit needed for public uploads since Nov 2, 2026; some uploads may default private per account settings | [VINS][REV][SHORTS-HELP] |
| AI / synthetic content flag | ✅ `status.containsSyntheticMedia` (boolean) | `youtube.upload` (insert) / `youtube.force-ssl` or `youtube` (update) | included in insert / 50 on update | Write-only in practice: "not returned by `videos.list`" | [VRES][VUPD][REV] |
| Native schedule | ✅ `status.publishAt` (requires `privacyStatus=private`, never-published video) | `youtube.upload` (insert) | included | Past time publishes immediately; on update must also send `private` | [VRES] |
| Metrics (Data API) | ✅ `statistics.viewCount`, `likeCount`, `commentCount` (`favoriteCount` always 0, `dislikeCount` private) | `youtube.readonly` (API key for public) | `videos.list` 1; `videos:batchGetStats` 1 (50 ids) | Near real time; `viewCount` = playback start, includes co-views since Nov 16, 2026 | [VRES][VLIST][BATCH] |
| Metrics (Analytics) | ✅ `views`, `engagedViews`, `estimatedMinutesWatched`, `averageViewDuration`, `averageViewPercentage`, `likes`, `comments`, `shares`, `subscribersGained`, `subscribersLost`, ... | `yt-analytics.readonly` + `youtube.readonly` | 1 request = 1 unit of Analytics quota; numeric limit ❓ | 48-72 h latency; low-traffic data suppressed (thresholds unpublished); split Shorts via `creatorContentType==SHORTS` | [AREP][AMET][AMODEL][AQUERY] |
| Retention curve | ✅ API: dimension `elapsedVideoTimeRatio` (100 points), metrics `audienceWatchRatio`, `relativeRetentionPerformance`, `startedWatching`, `stoppedWatching`, `totalSegmentImpressions`; filter `video==ID` required (one video per call) | `yt-analytics.readonly` + `youtube.readonly` | 1 request | Shorts support ❓ not documented; min views ❓ unpublished | [AREP][ADIM][AMET] |
| Traffic sources | ✅ `insightTrafficSourceType` (incl. `SHORTS`, `SHORTS_CONTENT_LINKS`, `SOUND_PAGE`, `HASHTAGS`, `VIDEO_REMIXES`, `YT_SEARCH`, `EXT_URL`...) + detail report (<= 25 rows) | `yt-analytics.readonly` + `youtube.readonly` | 1 request | videos x days <= 50,000 per query; metrics limited to `views`, `engagedViews`, `estimatedMinutesWatched` | [AREP][ADIM][AREV] |
| Read comments | ✅ `commentThreads.list` (by `videoId` / channel) | `youtube.force-ssl` (API key ok for public comments) | 1 | `comments.list` 1 for extra replies | [CTL][QUOTA] |
| Reply to a comment | ✅ `comments.insert` with `snippet.parentId` (top-level comment id) | `youtube.force-ssl` | 50 | New top-level comment: `commentThreads.insert`, 50 | [CINS][CTI][QUOTA] |
| Private reply / DM | ❌ no API | n/a | n/a | No DM or private-reply resource documented | (absence in [REV] and API reference) |
| Webhooks / push | ⚠️ only WebSub Atom feed per channel: new upload, title or description update; nothing for comments or stats | none (public hub) | none counted | Requires public HTTPS callback | [PUSH] |
| Delete post | ✅ `videos.delete` (204) | `youtube.force-ssl` or `youtube` (not `youtube.upload`) | 50 | | [VDEL][QUOTA] |
| Edit metadata | ✅ `videos.update` (title, description, tags, privacy, `publishAt`, flags); thumbnail via `thumbnails.set` (Shorts OK since Nov 3, 2026) | `youtube.force-ssl` or `youtube`; thumbnails also `youtube.upload` | 50 (update), 50 (thumbnail) | Omitted `description`/`tags` are cleared; `embeddable` etc. reset: always read-modify-write | [VUPD][THUMB][QUOTA] |
| Custom thumbnail | ✅ (incl. Shorts, after processing) | `youtube.upload` / `force-ssl` / `youtube` | 50 | 50 MiB max, jpeg/png | [THUMB] |
| Notify subscribers toggle | ✅ `notifySubscribers` (default true) | `youtube.upload` | included | | [VINS] |
| Made-for-kids declaration | ✅ `status.selfDeclaredMadeForKids` | with insert/update | included | Only updated if specified (Oct 15, 2026); enforcement on omission ❓ | [VRES][REV] |
