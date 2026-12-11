# TikTok official API research (for reelay)

Research date: December 2026. Sources: official TikTok docs only
(developers.tiktok.com = "DEV", business-api.tiktok.com = "BIZ").
Doc pages carry "last updated" dates of late Nov 2026. Where docs are silent, this file says "not documented".
Caveat: the BIZ portal pages are rendered client-side; WebFetch returned only titles, so BIZ facts below come from
search-result excerpts of the official BIZ pages (flagged "BIZ-excerpt") and should be re-verified in a browser.

## 0. Hypothesis verdicts

| # | Hypothesis | Verdict | Detail |
|---|---|---|---|
| H1 | Unaudited apps: posts forced private (SELF_ONLY), 5 users / 24h | ✅ confirmed | Exact: "up to 5 users to post in a 24 hour window"; account must also be private at posting time, else init fails `unaudited_client_can_only_post_to_private_accounts`. See section 3. |
| H2 | Inbox/draft upload (`video.upload`, `/v2/post/publish/inbox/video/init/`) allowed without audit | ⚠️ partially / ❓ | Endpoint, scope, behavior confirmed. Docs never say an audit is needed for Upload; the "unaudited" restriction text and error code appear only on Direct Post and Photo pages. App must still be approved for `video.upload` (app review). Cap: 5 pending shares per 24h per user. Explicit "no audit needed" statement: not documented. |
| H3 | Display API stats `view_count/like_count/comment_count/share_count`, scope `video.list`; `user.info.stats` gives follower_count | ✅ confirmed | Field names exact (section 7). |
| H4 | Retention / avg watch time / traffic source via official API | ⚠️ partially | Not in Display API or Research API. Present in TikTok API for Business (Accounts API) `GET /business/video/list/` fields `average_time_watched`, `total_time_watched`, `full_video_watched_rate`, `impression_sources`, `reach`, `audience_countries`. No per-second retention curve documented anywhere. Access gate: see section 8. |

## 1. OAuth / Login Kit

### 1.1 Authorize URL
- `https://www.tiktok.com/v2/auth/authorize/` (HTTPS only). Legacy `https://www.tiktok.com/auth/authorize/` is deprecated; apps must register a redirect URI and migrate. Source: https://developers.tiktok.com/doc/login-kit-web , https://developers.tiktok.com/doc/login-kit-manage-user-access-tokens
- Query params: `client_key`, `scope` (comma-separated), `redirect_uri` (must match a registered URI), `state` (anti-CSRF), `response_type=code`, optional `disable_auto_auth` (0 skip consent page when session valid, 1 always show). Source: https://developers.tiktok.com/doc/login-kit-web
- Users may approve only some toggleable scopes; callback returns `scopes` (granted), so always re-read granted scopes. Source: https://developers.tiktok.com/doc/login-kit-web
- Callback params: `code`, `scopes`, `state`, `error`, `error_description`. Authorization code lifetime: not documented. Source: https://developers.tiktok.com/doc/login-kit-web

### 1.2 PKCE
- Web page does not mention PKCE (not documented for web). Source: https://developers.tiktok.com/doc/login-kit-web
- Desktop: PKCE mandatory; `code_challenge` + `code_challenge_method=S256`; verifier 43-128 chars from `A-Za-z0-9-._~`, new per request.
  Gotcha: the doc says the challenge is the **hex** encoding of SHA256 (not RFC 7636 base64url), so standard PKCE libs may not work. Source: https://developers.tiktok.com/doc/login-kit-desktop
- Token exchange: `code_verifier` "needed for mobile and desktop apps". Source: https://developers.tiktok.com/doc/oauth-get-a-user-access-token

### 1.3 Redirect URI rules
- Web: absolute, must start with `https`, static (no query string), no fragment, max 10 URIs, each < 512 chars. localhost for web: not documented. Source: https://developers.tiktok.com/doc/login-kit-web
- Desktop: `http` or `https` allowed; hosts only `localhost` or `127.0.0.1`; port required; wildcard port `*` supported (e.g. `http://127.0.0.1:*/callback/`, `http://localhost:3455/callback/`). Source: https://developers.tiktok.com/doc/login-kit-desktop
- Implication for a CLI: use the Desktop flow (loopback + PKCE hex-S256) rather than the Web flow. Desktop apps "require a redirect URI and the v2 authorize URL". Source: https://developers.tiktok.com/doc/login-kit-manage-user-access-tokens

### 1.4 Token endpoint
- `POST https://open.tiktokapis.com/v2/oauth/token/`, `Content-Type: application/x-www-form-urlencoded`.
- Body: `client_key`, `client_secret`, `code` (URL-decoded), `grant_type=authorization_code`, `redirect_uri` (exact match), `code_verifier` (mobile/desktop).
- Response: `access_token`, `expires_in`, `refresh_token`, `refresh_expires_in`, `open_id`, `scope` (comma-separated), `token_type=Bearer`.
- Errors: `error`, `error_description`, `log_id` (example `invalid_request`: redirect_uri mismatch).
- Server-side only: every call carries `client_secret` (open-source CLI note: the secret must be supplied by each user from their own app). Source: https://developers.tiktok.com/doc/oauth-get-a-user-access-token , https://developers.tiktok.com/doc/oauth-user-access-token-management

### 1.5 Lifetimes and refresh
- Access token: 2 hours. Refresh token: 180 days. Docs advise scheduling from `expires_in` / `refresh_expires_in` rather than hard-coding. Source: https://developers.tiktok.com/doc/oauth-user-access-token-management
- Refresh **rotates**: "A refresh request will return a different `refresh_token`"; replace the stored one every time; using a replaced token makes later refreshes fail and the user must re-authorize. Source: https://developers.tiktok.com/doc/oauth-user-access-token-management
  Reelay consequence: persist the new refresh token atomically before using the new access token; serialize refreshes (no concurrent refresh).
- Refresh and revoke reference pages: the guessed URLs 404'd; endpoint paths for refresh (same `/v2/oauth/token/` with `grant_type=refresh_token`) and revoke (`/v2/oauth/revoke/`) were not verified in this research: not verified.
- Webhook `authorization.removed` fires on deauthorization (token already revoked). Source: https://developers.tiktok.com/doc/webhooks-events

### 1.6 Sandbox and test users
- Sandbox: toggle the app to "Sandbox" in the portal; up to 5 sandboxes. "Target users": up to 10 accounts, added via Sandbox settings (login to the TikTok account, accept Developer ToS; may take up to 1 hour to show). Source: https://developers.tiktok.com/doc/add-a-sandbox (via search excerpt)
- Sandbox does **not** offer Content Posting API for public videos (nor Data Portability). URL verification is only required for Content Posting API in sandbox. Apps never approved before must demo the integration in a sandbox for review. Source: https://developers.tiktok.com/doc/add-a-sandbox , https://developers.tiktok.com/doc/app-review-guidelines
- App review caveats relevant to open source: description "must not be for personal use" nor "still in development or testing"; needs a public website with visible privacy policy and ToS; demo video 1-5 files up to 50 MB showing every scope. Source: https://developers.tiktok.com/doc/app-review-guidelines
- Content Sharing Guidelines: apps that "serve only internal teams" or copy content from other platforms are not allowed. Source: https://developers.tiktok.com/doc/content-sharing-guidelines
  => A self-hosted tool where each user registers their own developer app is a grey zone for audit. Not documented how TikTok treats it.

## 2. Content Posting API

Base: `https://open.tiktokapis.com`. Product "Content Posting API" must be added to the app. Direct Post additionally requires enabling the Direct Post configuration in app settings. Source: https://developers.tiktok.com/doc/content-posting-api-get-started

### 2.1 Direct Post (video)
- Scope `video.publish` (app approved + user granted). Source: https://developers.tiktok.com/doc/content-posting-api-reference-direct-post
- Flow: `POST /v2/post/publish/creator_info/query/` -> `POST /v2/post/publish/video/init/` -> (FILE_UPLOAD only) PUT chunks -> poll `POST /v2/post/publish/status/fetch/`.
- Headers: `Authorization: Bearer {token}`, `Content-Type: application/json; charset=UTF-8`.
- `post_info`:
  - `privacy_level` (required): `PUBLIC_TO_EVERYONE` | `MUTUAL_FOLLOW_FRIENDS` | `FOLLOWER_OF_CREATOR` | `SELF_ONLY`; must be one of creator_info `privacy_level_options` else 403 `privacy_level_option_mismatch`.
  - `title` caption up to 2200 UTF-16 runes (hashtags/mentions parsed); `disable_duet`, `disable_stitch`, `disable_comment`; `video_cover_timestamp_ms`;
    `brand_content_toggle` (paid partnership, third-party), `brand_organic_toggle` (own business), `is_aigc` (AI-generated; video gets "Creator labeled as AI-generated" tag).
- `source_info`: `source` = `FILE_UPLOAD` (`video_size`, `chunk_size`, `total_chunk_count`) or `PULL_FROM_URL` (`video_url`, verified domain/prefix).
- Response: `data.publish_id` (<=64 chars), `data.upload_url` (<=256 chars, FILE_UPLOAD only, valid 1 hour), `error.code` (`ok` on success), `error.message`, `error.log_id`.
- Source for all of this: https://developers.tiktok.com/doc/content-posting-api-reference-direct-post

### 2.2 Upload / inbox draft (video)
- `POST /v2/post/publish/inbox/video/init/`, scope `video.upload`. Body `source_info` only (no `post_info`): same FILE_UPLOAD / PULL_FROM_URL fields. Response `publish_id`, `upload_url` (1 hour). Source: https://developers.tiktok.com/doc/content-posting-api-reference-upload-video
- Behavior: video lands as a draft; "the creator completes the post inside the TikTok app"; developers should tell users they "must click on inbox notifications to continue the editing flow in TikTok and complete the post." Source: https://developers.tiktok.com/doc/content-posting-api-reference-upload-video , https://developers.tiktok.com/doc/content-posting-api-get-started-upload-content
- Because there is no `post_info`, caption/privacy/AI label/brand flags are chosen by the user in the app for video drafts (inference from the request schema; docs do not describe the in-app editor). Photo MEDIA_UPLOAD does carry title/description into the flow (2.4).
- Limits: 6 init requests/min per user token; "at most 5 pending shares within any 24-hour period" per user (403 `spam_risk_too_many_pending_share`). Source: https://developers.tiktok.com/doc/content-posting-api-reference-upload-video
- Audit: the Get Started - Upload page says only that the app must be approved for `video.upload`; no audit mentioned. Source: https://developers.tiktok.com/doc/content-posting-api-get-started-upload-content
- Min TikTok app version: not stated for video; photo MEDIA_UPLOAD needs TikTok app >= 31.8 (`app_version_check_failed`). Source: https://developers.tiktok.com/doc/content-posting-api-reference-photo-post

### 2.3 Chunked upload (FILE_UPLOAD) and PULL_FROM_URL
Source: https://developers.tiktok.com/doc/content-posting-api-media-transfer-guide
- Chunk size 5 MB-64 MB; final chunk may be larger, up to 128 MB; `total_chunk_count` = floor(video_size / chunk_size); min 1, max 1000. Files < 5 MB: single request with `chunk_size` = file size. Files > 64 MB must be chunked. Chunks must be uploaded **sequentially**.
- PUT to `upload_url` (full URL with query) with `Content-Type` (`video/mp4`, `video/quicktime`, `video/webm`), `Content-Length` (exact chunk size, else 400), `Content-Range: bytes FIRST-LAST/TOTAL` (mismatch with progress -> 416).
- Responses: 206 chunk accepted, more expected; 201 all parts uploaded, processing starts; 403 upload_url expired; 404 no upload task; 5xx resend chunk.
- Video specs: MP4 (recommended)/WebM/MOV; H.264 (recommended)/H.265/VP8/VP9; 23-60 FPS; 360-4096 px each side; up to 4 GB; up to 10 minutes via API (per-user `max_video_post_duration_sec` may be lower).
- PULL_FROM_URL: HTTPS, **no redirects** (3xx invalid), domain or URL-prefix must be verified in the app (DNS signature recommended; domain covers subdomains but not parent; URL prefix `https://host/path/`, host must be a domain, not IP). Unverified -> 403 `url_ownership_unverified`. Download times out 1 hour after task start; TikTok ingress up to 100 Mbps.
  Reelay consequence: FILE_UPLOAD avoids domain verification for videos. Photos can only use PULL_FROM_URL (below), so photo posts need a verified public host.

### 2.4 Photo posts (carousels)
Source: https://developers.tiktok.com/doc/content-posting-api-reference-photo-post
- `POST /v2/post/publish/content/init/`, `media_type=PHOTO` (only value), `post_mode` = `DIRECT_POST` (scope `video.publish`) or `MEDIA_UPLOAD` (scope `video.upload`, inbox flow). 6 req/min per user token.
- `source_info`: only `PULL_FROM_URL`; `photo_images` list up to 35 public URLs on verified domain/prefix; `photo_cover_index` required (0-based).
- `post_info`: `title` <= 90 UTF-16 runes, `description` <= 4000, `privacy_level` (required for direct), `disable_comment`, `auto_add_music`, `brand_content_toggle`, `brand_organic_toggle` (direct only); top-level `is_aigc`.
- Image formats WebP/JPEG, up to 1080p, up to 20 MB each (media-transfer guide above). Per-image size on the photo page: not specified.

### 2.5 Status endpoint
`POST /v2/post/publish/status/fetch/`, body `{"publish_id": "..."}`, scope `video.upload` or `video.publish`, 30 req/min per token. Source: https://developers.tiktok.com/doc/content-posting-api-reference-get-video-status
- `status`: `PROCESSING_UPLOAD` (FILE_UPLOAD), `PROCESSING_DOWNLOAD` (PULL_FROM_URL), `SEND_TO_USER_INBOX` (upload flow: notification delivered), `PUBLISH_COMPLETE` (direct: live; upload: user opened notification and posted), `FAILED` (+ `fail_reason`).
- Other data: `uploaded_bytes`, `downloaded_bytes`, `publicaly_available_post_id` (sic; `list<int64>`, filled only when public and moderated, usually < 1 min, sometimes hours; a list because one draft can yield several posts).
  Reelay consequence: for private/SELF_ONLY or draft posts the video id is not documented to be returned; map via `/v2/video/list/` later.
- `fail_reason`: `file_format_check_failed`, `duration_check_failed`, `frame_rate_check_failed`, `picture_size_check_failed`, `internal` (retry), `video_pull_failed`/`photo_pull_failed`, `publish_cancelled`, `auth_removed`, `spam_risk_too_many_posts`, `spam_risk_user_banned_from_posting`, `spam_risk_text`, `spam_risk`.
- Errors: 400 `invalid_publish_id` / `token_not_authorized_for_specified_publish_id`; 401 `access_token_invalid` / `scope_not_authorized`; 429 `rate_limit_exceeded`; 5xx `internal_error`.

### 2.6 creator_info
`POST /v2/post/publish/creator_info/query/`, scope `video.publish`, 20 req/min per token. Must be called when rendering the export page. Source: https://developers.tiktok.com/doc/content-posting-api-reference-query-creator-info
- Fields: `creator_avatar_url` (valid 2h), `creator_username`, `creator_nickname`, `privacy_level_options` (public account: `PUBLIC_TO_EVERYONE`, `MUTUAL_FOLLOW_FRIENDS`, `SELF_ONLY`; private account: `FOLLOWER_OF_CREATOR`, `MUTUAL_FOLLOW_FRIENDS`, `SELF_ONLY`), `comment_disabled`, `duet_disabled`, `stitch_disabled`, `max_video_post_duration_sec`.
- HTTP-200 error codes: `spam_risk_too_many_posts` (daily API post cap), `spam_risk_user_banned_from_posting`, `reached_active_user_cap`.

### 2.7 Required UX for Direct Post
Source: https://developers.tiktok.com/doc/content-sharing-guidelines
1. Fetch fresh creator info at page render; show creator nickname; stop if creator cannot post now; validate duration vs `max_video_post_duration_sec`.
2. User must be able to enter a title; privacy chosen manually from `privacy_level_options` dropdown with **no default**; Comment/Duet/Stitch toggles unchecked by default, greyed out if disabled in creator settings (photos: only Comment).
3. Music Usage Confirmation text before publish button: "By posting, you agree to TikTok's Music Usage Confirmation."
4. Commercial content disclosure toggle off by default; on -> checkboxes "Your brand" (label "Promotional content") and "Branded content" (label "Paid partnership"); publish disabled if on but none chosen; branded content cannot be `SELF_ONLY`; with branded content the declaration becomes "...Branded Content Policy and Music Usage Confirmation".
5. Show a preview; title/hashtags editable; upload only after explicit consent; warn that processing may take minutes; poll status or use webhooks.
- No watermarks / brand overlays / promo text on shared content (risk: deleted content or disabled account).
- AI label: the guidelines page has no guidance; the API flag is `is_aigc` (direct post video, photo post). Display API also returns `is_aigc`.
- These rules apply to Direct Post; they are what the audit reviews (see 3). Whether they apply to Upload/inbox: not documented (UX for inbox flow is the TikTok app itself).
- Implication: a fully headless/"scheduled" Direct Post tool cannot satisfy points 2-5 as written (no default privacy, explicit per-post consent). Not documented whether an audit can be passed by a non-interactive tool.

### 2.8 Rate limits and caps (posting)
- Direct Post init, Photo init, Upload init: 6 requests/min per user access token. creator_info: 20/min. status: 30/min. Sources: pages in 2.1, 2.2, 2.4, 2.5, 2.6.
- Per-creator daily post cap: "usually about 15 posts per day", shared across all Direct Post clients (error `spam_risk_too_many_posts`). Exact number "varies": official wording is "usually about 15". Source: https://developers.tiktok.com/doc/content-sharing-guidelines
- Active-creator cap per client per 24h: from audit-form estimates (`reached_active_user_cap`); 5 for unaudited. Source: same.
- Upload (inbox): 5 pending shares / 24h / user. Source: 2.2.
- Daily caps under inbox flow other than pending shares: not documented.

## 3. Audit

Sources: https://developers.tiktok.com/doc/content-sharing-guidelines , https://developers.tiktok.com/doc/content-posting-api-get-started , https://developers.tiktok.com/doc/content-posting-api-reference-direct-post
- Unaudited clients: all content restricted to private viewing (`SELF_ONLY`); at most **5 users** may post per 24 hours; those accounts must be **private** at posting time (else init -> 403 `unaudited_client_can_only_post_to_private_accounts`); to make a post public later the owner must switch the account to public and set the post to "Everyone".
- Audit unlocks: public/other visibility for Direct Post and a higher active-creator cap (derived from usage estimates in the audit form). Verifies "compliance with our Terms of Service" after you have tested the integration.
- Prerequisites: working integration, UX conforming to the guidelines (2.7), app already approved/reviewed with the scopes (app review: demo video, public website, privacy policy, not "personal use"; first-time apps demo in sandbox). Source: https://developers.tiktok.com/doc/app-review-guidelines
- Application form location (`developers.tiktok.com/application/content-posting-api`), turnaround time, rejection criteria: not documented in the official pages fetched (third-party blogs mention them; ignored).
- Intended use: "authentic creators posting original content to a wide audience". Source: content-sharing-guidelines.
- Does Upload (inbox) require audit? Not documented (see H2). No unaudited-specific error is listed on the Upload init page.

## 4. Comments and DMs

- Developers platform (Display API / Content Posting): **no comment scope or endpoint**. The scopes reference lists none. Source: https://developers.tiktok.com/doc/tiktok-api-scopes
- Research API: Query Video Comments exists (comment text, likes, replies, time; `display_name` added May 2026), but only for approved non-commercial researchers (academic / non-profit, US/EEA/UK/CH/CA, Brazil limited), 1,000 requests/day, 100,000 records/day. Not usable by reelay. Sources: https://developers.tiktok.com/products/research-api , https://developers.tiktok.com/doc/changelog
- TikTok API for Business, Accounts API (organic) - BIZ-excerpt: `/business/comment/list/`, `/business/comment/reply/list/` (read, scope id 18030100 "Get Business Comment"), `/business/comment/create/`, `/business/comment/reply/create/`, plus like/hide/delete (scope id 18030200 "Manage Business Comment"), owned videos only. A `comment.update` webhook is reported. Sources: https://business-api.tiktok.com/portal/docs/get-comments-on-an-owned-video/v1.3 , https://business-api.tiktok.com/portal/docs/permission-scope/v1.3 , https://business-api.tiktok.com/portal/docs/get-all-replies-to-a-comment/v1.3
- Do not confuse with Ads comment endpoints (`/open_api/v1.3/comment/list/`, `/comment/post/`, need `advertiser_id`, ad comments only). Source: https://github.com/tiktok/tiktok-business-api-sdk/blob/main/python_sdk/docs/CommentsApi.md
- DMs: **Business Messaging API** (BIZ): endpoints under "Direct messages" (send message to a conversation, list conversations, list messages, upload/download image, check capability, enable/disable and get Comment-to-Message setting) plus Business Messaging Webhook config endpoints. Requires prior data security/privacy review and access approval; only Advanced Access accounts or Verified Business Accounts; region limits (reported not available in EEA/CH/UK). Sources: https://business-api.tiktok.com/portal/docs/business-messaging-api-overview/v1.3 , https://business-api.tiktok.com/portal/docs/access-to-business-messaging-api/v1.3 , https://business-api.tiktok.com/portal/docs/direct-messages/v1.3 (all BIZ-excerpt).
  Window/rate rules (48h window, 10 business messages) come from third-party blogs only: not documented in official excerpts fetched. A comment-to-DM "private reply" exists as "Comment-to-Message" settings; exact semantics not verified.

## 5. Native scheduling

- Content Posting API (Direct Post, Upload, Photo): no scheduling parameter in any request schema. Not supported. Sources: pages in 2.1, 2.2, 2.4.
- Business API publish `POST /business/video/publish/`: no scheduling parameter found in search excerpt of official page; not supported/not documented. It uses `video_url` (verified URL) and `is_brand_organic`. Source: https://business-api.tiktok.com/portal/docs/publish-a-public-video-post-to-an-owned-account/v1.3 (BIZ-excerpt).
- Scheduling exists only in TikTok's web UI (not API; not covered by official API docs). Reelay must run its own scheduler.

## 6. Webhooks

Source: https://developers.tiktok.com/doc/webhooks-overview , https://developers.tiktok.com/doc/webhooks-events , https://developers.tiktok.com/doc/webhooks-verification
- Callback URL configured in the portal; HTTPS POST JSON; must reply 200 immediately; retries with exponential backoff up to 72 h; at-least-once (be idempotent). Subscribing = all events.
- Common body: `client_key`, `event`, `create_time`, `user_openid`, `content` (serialized JSON string).
- Documented events on events page: `authorization.removed` (reasons 0-5), `video.upload.failed` and `video.publish.completed` (Video Kit `share_id`), `portability.download.ready`.
- Content Posting events (e.g. `post.publish.*`): the status page mentions a webhook for `publish_cancelled`, and UX guidelines say "poll status or use webhooks", but event names/payloads for Content Posting are not on the events page: not documented here.
- Verification: header `TikTok-Signature: t=<ts>,s=<sig>`; HMAC-SHA256 over `"{t}.{raw_body}"` with `client_secret`; check timestamp tolerance.
- A public webhook endpoint is hard for a local CLI; polling `status/fetch` (30/min) is the practical path.

## 7. Display API (stats)

Base `https://open.tiktokapis.com`. Public-only data. Rate limit: default **600 requests per minute** per endpoint for `/v2/user/info/`, `/v2/video/list/`, `/v2/video/query/` (sliding 1-minute window, enforced separately per API; 429 `rate_limit_exceeded`; higher limits by request through the support page). Whether it is per app or per token: not documented. Source: https://developers.tiktok.com/doc/tiktok-api-v2-rate-limit

### 7.1 `POST /v2/video/list/` (scope `video.list`)
- `fields` as query param; body `max_count` (default 10, max 20), `cursor` (UTC ms timestamp; videos posted before it). Response `videos`, `cursor`, `has_more`; newest first by `create_time`. Only the user's **public** videos. Source: https://developers.tiktok.com/doc/tiktok-api-v2-video-list
- Consequence: private (SELF_ONLY) posts from an unaudited app and drafts are not listed/measurable.

### 7.2 `POST /v2/video/query/` (scope `video.list`)
- Body `filters.video_ids` (<= 20 per request); `fields` query param. Also refreshes expired `cover_image_url`. Source: https://developers.tiktok.com/doc/tiktok-api-v2-video-query

### 7.3 Video object fields (exact)
`id`, `create_time` (int64 seconds), `cover_image_url` (expires after 6 h), `share_url`, `video_description` (<=150 chars), `duration` (s), `height`, `width`, `title` (<=150 chars), `embed_html`, `embed_link`, `like_count` (int32), `comment_count` (int32), `share_count` (int32), `view_count` (int64), `is_aigc` (bool). Source: https://developers.tiktok.com/doc/tiktok-api-v2-video-object , https://developers.tiktok.com/doc/tiktok-api-v2-video-query
- Not present: saves/favorites, watch time, reach, retention, traffic source, profile visits. Metric freshness/latency of Display counts: not documented.
- Note: query docs example uses `fps` which is not a listed field (doc inconsistency).

### 7.4 `GET /v2/user/info/` (query param `fields`)
Source: https://developers.tiktok.com/doc/tiktok-api-v2-get-user-info
- `user.info.basic`: `open_id`, `union_id`, `avatar_url`, `avatar_url_100`, `avatar_large_url`, `display_name`.
- `user.info.profile`: `bio_description`, `profile_deep_link`, `is_verified`, `username`.
- `user.info.stats`: `follower_count`, `following_count`, `likes_count`, `video_count` (public videos).
- Scope descriptions: https://developers.tiktok.com/doc/tiktok-api-scopes

## 8. Retention / watch time / traffic sources

- Display API: no (7.3). Research API: public video metadata only, no analytics; archived data, stats can lag up to 10 days. Source: https://developers.tiktok.com/products/research-api
- TikTok API for Business, Accounts API (BIZ-excerpt of official page https://business-api.tiktok.com/portal/docs/get-post-data-of-a-tiktok-account/v1.3):
  - `GET https://business-api.tiktok.com/open_api/v1.3/business/video/list/` with `business_id` (= `open_id` returned by `/tt_user/oauth2/token/`), `fields` JSON array, header `Access-Token`.
  - Fields: `item_id`, `create_time`, `thumbnail_url`, `share_url`, `embed_url`, `caption`, `video_views`, `likes`, `comments`, `shares`, `reach`, `video_duration`, `full_video_watched_rate`, `total_time_watched`, `average_time_watched`, `impression_sources` (array of `{impression_source, percentage}`; values seen: Follow, For You, Hashtag, Personal Profile; fractions 0-1), `audience_countries`.
  - Latency: first six fields real time; the rest T+24-48 h (UTC). Empty values when video had no activity for > 7 days. Lifetime totals only (no daily series per video, per Adverity connector doc, third-party).
  - Scope: "TikTok Accounts > Get Account Media" (scope id 18020000 "Business Media"). Note `video_views` counts organic and paid. Source: BIZ-excerpt + https://business-api.tiktok.com/portal/docs/permission-scope/v1.3
  - Access caveat: at least one metric is flagged as only available to TikTok accounts with "Advanced Access" or Verified Business Accounts; which metrics: not verified (page not fully readable). Data latency page: https://business-api.tiktok.com/portal/docs/accounts-insights-data-latency/v1.3
  - Auth: separate Business developer app (TikTok API for Business portal), tokens via `https://business-api.tiktok.com/open_api/v1.3/tt_user/oauth2/token/`, refresh `/tt_user/oauth2/refresh_token/`, revoke `/tt_user/oauth2/revoke/`, scope check `/tt_user/token_info/get/`. Source: https://business-api.tiktok.com/portal/docs/accounts-api-authentication/v1.3 (BIZ-excerpt). App approval process / who can get access: not documented in what could be read.
- Per-second retention curve: not documented in any official API. Only average watch time and full-view rate (completion %) are scalar values. Daily account insights (`user.insights`) are reported by third parties only; not verified officially.
- `smb.creator_data.read` (LIVE) gives daily stats for partner creators; scope exists but is for partner programs. Source: https://developers.tiktok.com/doc/tiktok-api-scopes

## 9. Deleting posts

- `video.manage` scope: inspect editable elements, edit, check edit status, delete published posts of the user (deleted posts restorable within 30 days). The "Target APIs" column was empty, endpoint paths were not found in the fetched docs: endpoint not verified. Source: https://developers.tiktok.com/doc/tiktok-api-scopes
- Via the Business API: delete post endpoint not verified. Comment delete exists (4).

## 10. Capability table

| Capability | Supported? | Scope | Audit needed? | Notes | Source |
|---|---|---|---|---|---|
| Direct publish video | Yes | `video.publish` | Yes for non-private; unaudited = SELF_ONLY, private account, 5 users/24h | `/v2/post/publish/video/init/`; ~15 posts/day/creator; strict UX rules | https://developers.tiktok.com/doc/content-posting-api-reference-direct-post |
| Inbox draft upload (video) | Yes | `video.upload` | Not documented (app approval for scope required) | `/v2/post/publish/inbox/video/init/`; user finishes in app; 5 pending shares/24h; no caption in API | https://developers.tiktok.com/doc/content-posting-api-reference-upload-video |
| Photo carousel | Yes | `video.publish` (DIRECT_POST) / `video.upload` (MEDIA_UPLOAD) | Same as video | `/v2/post/publish/content/init/`; <=35 images, PULL_FROM_URL only (verified domain); MEDIA_UPLOAD needs TikTok app >= 31.8 | https://developers.tiktok.com/doc/content-posting-api-reference-photo-post |
| AI label | Yes (direct/photo) | `video.publish` | Not documented | `is_aigc`; not in inbox video schema (user sets in app); readable back via `is_aigc` in Display | https://developers.tiktok.com/doc/content-posting-api-reference-direct-post |
| Native schedule | No | - | - | No field in any posting API; reelay must queue | see section 5 |
| Metrics: views, likes, comments, shares | Yes (public videos) | `video.list` | No audit documented (app approval) | `view_count`, `like_count`, `comment_count`, `share_count`; 600 rpm | https://developers.tiktok.com/doc/tiktok-api-v2-video-object |
| Metrics: followers etc. | Yes | `user.info.stats` | Not documented | `follower_count`, `following_count`, `likes_count`, `video_count` | https://developers.tiktok.com/doc/tiktok-api-v2-get-user-info |
| Metrics: reach, avg watch time, completion rate | Yes, Business API only | Business "Get Account Media" | Access tier: not verified (Advanced Access mentioned) | `reach`, `average_time_watched`, `total_time_watched`, `full_video_watched_rate`; T+24-48h | https://business-api.tiktok.com/portal/docs/get-post-data-of-a-tiktok-account/v1.3 |
| Retention curve | No | - | - | Not documented anywhere officially | section 8 |
| Traffic sources | Yes, Business API only | Business "Get Account Media" | Same as above | `impression_sources` (Follow / For You / Hashtag / Personal Profile as fractions) | same as above |
| Read comments | Business API only (no Display) | Business "Get Business Comment" (18030100) | Not verified | Research API comments are researcher-only | https://business-api.tiktok.com/portal/docs/get-comments-on-an-owned-video/v1.3 |
| Reply to comment | Business API only | Business "Manage Business Comment" (18030200) | Not verified | `/business/comment/reply/create/` | https://business-api.tiktok.com/portal/docs/permission-scope/v1.3 |
| Private reply DM | Partly: Business Messaging API (reply to user-initiated chats; Comment-to-Message setting) | Separate access grant | Yes: Advanced Access / Verified Business Account + review; not EEA/UK/CH (reported) | Business cannot start a conversation (third-party report) | https://business-api.tiktok.com/portal/docs/business-messaging-api-overview/v1.3 |
| Webhooks | Yes (limited) | n/a | n/a | `authorization.removed`, Video Kit events; Content Posting event names not documented here; `TikTok-Signature` HMAC | https://developers.tiktok.com/doc/webhooks-events |
| Delete post | Scope exists, endpoint unverified | `video.manage` | Not documented | Deleted posts restorable 30 days | https://developers.tiktok.com/doc/tiktok-api-scopes |

## 11. Recommended reelay approach

1. V3a (inbox drafts): use Upload flow (`video.upload`, `/v2/post/publish/inbox/video/init/`, FILE_UPLOAD with chunking; avoids domain verification; photos need a verified public URL). It is the only publish path with no documented audit gate and no UX compliance burden, at the cost of a manual final tap per post (5 pending shares/24h/user cap; the user must tap the inbox notification). Track with `status/fetch` until `SEND_TO_USER_INBOX`, then `PUBLISH_COMPLETE`. Caption/AI label/privacy are set by the user in the app; reelay can show the caption for copy-paste. Confirm empirically that an unaudited, non-private account can use the inbox flow (not documented).
2. Direct Post stays optional/later: needs audit, interactive consent UI, loopback OAuth is fine but a headless scheduler conflicts with guideline wording. Unaudited it is only useful for self-tests (SELF_ONLY, private account, 5 users).
3. Auth: Desktop Login Kit flow (loopback `http://127.0.0.1:*/callback/`, PKCE with hex SHA256). Store rotated refresh token atomically; refresh at ~2h; re-auth every 180 days of inactivity. User brings their own app credentials (`client_key`/`client_secret`); warn that app review may reject "personal use" apps; sandbox allows up to 10 target users without review.
4. Metrics source: Display API for counts (`view_count`, `like_count`, `comment_count`, `share_count`) and `user.info.stats` for followers, polled on a schedule (600 rpm is ample; 20 ids per query call). Public videos only, so SELF_ONLY posts are invisible. Optional "pro" adapter on the Business API for `average_time_watched`, `full_video_watched_rate`, `impression_sources`, `reach`, comments; separate app/auth, access tier to be confirmed. No retention curve: use average watch time / duration as proxy.
5. Measuring reach by publication method: record `publish_id`, method (`inbox` / `direct` / `business`), publish time and, once public, the video `id` (match by `create_time` and description from `/v2/video/list/`; `publicaly_available_post_id` only for public moderated posts). Store per-method snapshots of counts at fixed ages (e.g. 1h, 24h, 72h, 7d) to compare, since inbox/manual posts differ in caption/music/timing edits made in-app. Keep Business-API `impression_sources` (For You share) as the primary reach-quality signal per method when available.
6. Scheduling, retries, and rate-limit handling (6/min init, 30/min status) belong in reelay's own queue; no native scheduling.
7. Comments/DMs: out of scope for the Display-based core; only via Business API and gated access.
