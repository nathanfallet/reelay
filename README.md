# reelay

**Short-video relay.** reelay is a self-hosted tool for short videos (Instagram Reels, YouTube Shorts,
TikTok). It publishes them on as many accounts as you want and measures them over time in one
normalized format. It also lets you answer their comments and flags accounts that look silently
throttled.

The same features are available from a web dashboard, a REST API and an **MCP** server, so an AI agent
can run the whole publishing loop: upload, schedule, check the cadence, read the stats, reply to
comments.

reelay is single-user and runs on your own machine or server. You bring your own developer app for each
platform; nothing goes through a third-party service.

## What it does

| | Instagram | YouTube | TikTok |
|---|---|---|---|
| **Publish** | Reels and carousels, through the API | Shorts, through the API (resumable upload) | Draft sent to the creator's TikTok inbox; you tap "post" in the app |
| **Options** | Trial reels, AI label, share to feed | AI label (`containsSyntheticMedia`) | Set in the app |
| **Metrics** | Views, reach, likes, comments, shares, saves, reposts, watch time, skip rate | Views, engaged views, likes, comments, shares, watch time, subscribers gained, traffic sources | Views, likes, comments, shares (public videos) |
| **Retention curve** | Not available from the API | 100 points, from YouTube Analytics | Not available from the API |
| **Comments** | Read, reply, private reply (comment to DM) | Read, reply | Not available from the API |

[docs/PLATFORMS.md](docs/PLATFORMS.md) has the full capability table, checked against each platform's
official documentation. The detailed research behind it is in [docs/platforms/](docs/platforms).

What reelay does for every platform:

- **One queue and a cadence guard.** reelay schedules everything itself. By default an account gets at
  most 4 posts per 24 hours, at least 90 minutes apart; both are configurable globally and per account.
  A refused slot comes with the reason and the next free time.
- **Metric snapshots.** Readings are taken at H+1, H+2, H+6, H+24, D+3, D+7, then weekly up to 90
  days, and every post (old and imported ones included) is also read again every 24 hours for as long
  as it is online, so its totals stay current. Readings are append-only: you keep the growth curve of
  every video and can compare videos at the same age. A metric a platform does not give is `null`,
  never `0`.
- **Posts already published.** When an account is connected, reelay imports its whole history (and
  then checks for new posts every 6 hours, which also picks up what you publish by hand in the apps), so
  every post is measured, not only those reelay published.
- **API or nothing.** Every number comes from an official API, read in the background. When a platform
  exposes nothing for a metric, reelay leaves it empty.
- **Followers over time.** Each account's followers, following and posts count are read every 6 hours
  (Instagram, YouTube), so the followers gained per day can be followed.
- **Each post against its account's usual.** Views at H+2, H+24 and D+3 are compared to the median of
  the account's 10 previous posts at the same age (views between two readings are interpolated, and an
  age that no reading came close to stays empty). Each account also gets its views gained per UTC day,
  its median views at 24 h and its posts over 3× that median.
- **Account watch (Instagram).** Follow other people's public professional accounts to study them: they
  are read once a day through the official Business Discovery API (followers, their 50 latest posts with
  views, likes and comments), with no login of theirs. Each post is compared to its own account's median
  at the same age; the outliers (×3, ×5, ×10), the flops (under half) and median breaks come out, with
  what the winners share (caption length, hours, like and comment rates). Personal accounts cannot be read.
- **Throttle alerts.** An alert is raised when a video is still under a few views at H+2, or when an
  account's latest videos all sit far below its median.
- **Comments.** Comments are polled in the background and stored with each publication. From the
  dashboard, the API or the MCP you can list the unanswered ones, reply to them or ignore them. On
  Instagram, a webhook can deliver them as they are posted (see below); polling stays as the safety
  net. A failed read is shown with the publication and retried within the hour.
- **Comment triggers.** A keyword in a comment sends a DM (Instagram private reply), once per person,
  with an optional public reply.
- **Compare by publication method.** API, inbox draft and manual publications are tagged, so you can
  see whether the method changes the reach.
- **Retries.** Rate limits, quotas and temporary errors are retried through RabbitMQ at the time the
  platform asks for.

## Quick start

Requirements: JDK 21+ and Docker.

```sh
docker compose up -d          # MySQL 8.4 (:3307) + RabbitMQ (:5673, management UI :15673)
./gradlew :app:run            # reelay on http://localhost:8090
curl localhost:8090/health    # -> OK
```

Open **http://localhost:8090**. Then:

1. Go to **Settings** and enter the credentials of the platforms you want (see [Connect the
   platforms](#connect-the-platforms)). The Settings page also shows the exact OAuth redirect URI to
   register for each platform.
2. Go to **Accounts** and click **Connect** for each account.
3. Create a post from **Posts → New post**, or ask your agent to.

The database schema is created by Flyway on the first start. An encryption key is generated into
`./data/encryption.key` if you did not provide one.

## Configuration

Only the infrastructure is configured with environment variables. Everything about the platforms (app
credentials, public URL, cadence, monitoring thresholds) is set at runtime on the **Settings** page.
It is stored in the database, and secrets are sealed with the encryption key.

| Variable | Default | Purpose |
|---|---|---|
| `REELAY_PORT` | `8090` | HTTP port |
| `REELAY_DB_PROTOCOL` | `mysql` | `mysql`, or `h2` for a file database without a server |
| `REELAY_DB_HOST` / `REELAY_DB_PORT` | `localhost` / `3307` | MySQL server |
| `REELAY_DB_NAME` / `REELAY_DB_USER` / `REELAY_DB_PASSWORD` | `reelay` / `root` / empty | MySQL database and credentials |
| `REELAY_DB_DIR` | `./data` | H2 database directory |
| `REELAY_RABBITMQ_HOST` / `REELAY_RABBITMQ_PORT` | `localhost` / `5673` | RabbitMQ |
| `REELAY_RABBITMQ_USER` / `REELAY_RABBITMQ_PASSWORD` | `guest` / `guest` | RabbitMQ credentials |
| `REELAY_ENCRYPTION_KEY` | generated | Base64 of 32 random bytes (`openssl rand -base64 32`). It seals the platform secrets and account tokens. In production, set it and back it up separately from the database. |
| `REELAY_ENCRYPTION_KEY_FILE` | `./data/encryption.key` | Where the generated key is kept when `REELAY_ENCRYPTION_KEY` is empty |
| `REELAY_ACCESS_TOKEN` | empty | When set, every page, API call and MCP request needs it (login form, or `Authorization: Bearer …`) |
| `REELAY_MEDIA_DIR` | `./data/media` | Where uploaded videos and images are kept |
| `REELAY_TRUST_PROXY` | `false` | Read the `X-Forwarded-*` headers of a reverse proxy (scheme, host, client address). Only set it when reelay is reachable through that proxy alone. |
| `OTEL_*` | | Standard OpenTelemetry variables: traces and metrics go over OTLP to `OTEL_EXPORTER_OTLP_ENDPOINT` (default `localhost:4317`); `OTEL_SDK_DISABLED=true` turns them off |

**Set `REELAY_ACCESS_TOKEN` as soon as reelay is reachable from outside your machine.** Without it,
reelay only answers requests addressed to `localhost`: reached under any other name (a server address,
a tunnel), it refuses with a 503 that says to set the token. The health check, the OAuth callbacks and
the signed media links stay open, because the platforms call them. After 10 wrong tokens in 15
minutes, the login form refuses that address for a while.

## Make reelay reachable over HTTPS

Instagram downloads the media to publish from a URL, and Instagram and TikTok only accept HTTPS
redirect URIs. So, to use those two platforms, reelay must be reachable from the internet over HTTPS.
YouTube works on `localhost`.

- On a server, put reelay behind your usual reverse proxy with a certificate, and set
  `REELAY_TRUST_PROXY=true` so reelay sees the real scheme and client address. On Kubernetes, use the
  Helm chart below.
- On your own machine, use a tunnel (Cloudflare Tunnel, ngrok, Tailscale Funnel…) to port 8090.

Then set **Settings → General → Public base URL** to that HTTPS URL, for example
`https://reelay.example.com`. The OAuth redirect URIs and the signed media links are built from it.
Also set `REELAY_ACCESS_TOKEN`.

## Deploy on Kubernetes (Helm)

The chart in [`helm/reelay`](helm/reelay) runs reelay with its own MySQL and RabbitMQ (Bitnami
subcharts), a volume for the media, and an ingress with TLS. It needs an ingress controller and, for
the certificate, cert-manager or an existing TLS secret.

Write your own values file, for example `my-values.yaml`:

```yaml
ingress:
  className: nginx
  host: reelay.example.com
  annotations:
    cert-manager.io/cluster-issuer: letsencrypt   # your issuer
  tls:
    enabled: true
    secretName: reelay-tls
```

Then install it:

```shell
helm install reelay ./helm/reelay -n reelay --create-namespace -f my-values.yaml
```

The values worth knowing (see [`values.yaml`](helm/reelay/values.yaml) for all of them):

| Value | Default | Purpose |
|---|---|---|
| `ingress.host`, `ingress.className`, `ingress.annotations` | `reelay.example.com`, empty, nginx upload limits | Public address; the nginx annotations allow 1 GB uploads |
| `ingress.tls.enabled` / `ingress.tls.secretName` | `true` / `reelay-tls` | HTTPS certificate secret |
| `auth.accessToken` / `auth.encryptionKey` | generated | Leave empty to have them generated once and kept across upgrades |
| `auth.existingSecret` | empty | Use your own secret (keys `access-token` and `encryption-key`) instead |
| `persistence.size` | `20Gi` | Media volume; kept when the release is uninstalled |
| `mysql.enabled` / `rabbitmq.enabled` | `true` | Set to `false` and fill `database.*` / `messaging.*` to use servers you already run |
| `telemetry.otlpEndpoint` | empty | OTLP collector for traces and metrics; empty turns telemetry off |
| `image.tag` / `image.pullPolicy` | `latest` / `Always` | `latest` is published on every push to `main` |

Read the generated access token, to log in:

```shell
kubectl -n reelay get secret reelay -o jsonpath='{.data.access-token}' | base64 -d
```

**Back up the encryption key** outside the cluster: without it, the platform secrets and account
tokens stored in the database can't be read back.

```shell
kubectl -n reelay get secret reelay -o jsonpath='{.data.encryption-key}' | base64 -d
```

Then set **Settings → General → Public base URL** to `https://` + your host.

To update reelay after a push to `main`, restart it: it pulls the newest image.

```shell
kubectl -n reelay rollout restart deployment/reelay
```

## Connect the platforms

Each platform needs a developer app of your own. You create it once, then paste its credentials into
**Settings**. The redirect URI to register is always `<public base URL>/oauth/<platform>/callback`, and
the Settings page shows the exact value.

### Instagram

reelay uses the Instagram API with professional accounts (Business or Creator). No Facebook Page is
needed. Meta has two setups: **Unified login**, the only one offered to Meta apps created since late
2026, and **Instagram login**, still available in older apps. The steps below are for Unified login;
the dashboard is in English, so the labels are too.

1. Switch each Instagram account to a **professional account** (Instagram app → Settings → Account type
   and tools).
2. On [developers.facebook.com/apps](https://developers.facebook.com/apps), select **Create app**:
   - Use case: **Manage messaging & content on Instagram**.
   - Business portfolio: pick yours (or create one). Unified login requires the app to belong to one.
3. In the app, open **Use cases** → **Manage messaging & content on Instagram** → **Customize** →
   **API setup with Unified login**.
4. Under **Configure your app**, select **Create new configuration**:
   - Keep the Instagram account asset. The ad account can be skipped.
   - With **Edit permissions**, keep `instagram_basic`, `instagram_content_publish`,
     `instagram_manage_comments`, `instagram_manage_messages`, and add `instagram_manage_insights`
     (statistics).
   - Set the token expiration to **Never** if offered: reelay can't renew these tokens, so an
     expiring one means reconnecting the account.
   - Select **Use this configuration**, enter the redirect URL shown on reelay's Settings page
     (`https://<your host>/oauth/instagram/callback`) under **Redirect URL**, and **Save**.
   - Note the **configuration ID**.
5. Under **Generate access tokens**, select **Add account** and invite each Instagram account as an
   **Instagram Tester**. Accept the invitation on instagram.com, logged in to that account: **Settings**
   → **Website permissions** → **Apps and websites** → **Tester invites**.
6. Open **App settings** → **Basic** and note the **App ID** and **App secret** (the Meta ones).
7. In reelay, open **Settings → Instagram** and fill in the **App ID**, **App secret** and **Unified
   login configuration ID**. Keep the Graph API version at its default.
8. Open **Accounts → Connect an Instagram account**. Meta's login page opens on facebook.com, with a
   **Log in with Instagram** option next to Facebook: either works. Then pick the business portfolio
   and the Instagram account(s) to share, and accept the permissions. Each shared account is
   connected. Logging in with Instagram opens in the browser, so you need the account's password.

Older app with **API setup with Instagram login**: leave the configuration ID empty and use the
**Instagram app ID** and **Instagram app secret** shown on that page instead (not the Meta ones), with
the same redirect URI under **Set up Instagram business login**. Its tokens last 60 days and reelay
refreshes them in the background. Accounts already connected keep the setup they were connected with.

Notes:

- With **Standard Access** (the default), the app works for accounts that have a role on it, which
  covers your own accounts. You need Meta's App Review and Business Verification (*Advanced Access*)
  only to serve accounts you do not manage.
- Comments are polled every few minutes. For instant comment triggers, set up the webhook below.
- Instagram caps API-published posts per account per 24 hours (50 or 100, depending on the page of
  Meta's docs). reelay's cadence guard stays far below that.
- `Invalid platform app` when connecting means the app ID doesn't match the setup: the Meta app ID with
  Unified login (configuration ID set), the Instagram app ID with Instagram login.
- If the login goes straight back to reelay with `Requires instagram_basic permission`, without asking
  for a business portfolio or Instagram accounts, the configuration ID is the wrong one. Configurations
  also exist under **Facebook Login for Business → Configurations**, but only the one created under
  **API setup with Unified login → Configure your app** requests Instagram access. Then remove the app
  under Facebook's **Settings & privacy → Settings → Business integrations** so Meta asks again, and
  reconnect.

#### Real-time comments (optional webhook)

Without a webhook, a comment waits for the next poll (a few minutes) before its trigger sends the DM.
With it, Meta calls reelay as soon as the comment is posted.

1. In reelay, open **Settings → Instagram** and set **Webhook verify token** to a random string of your
   choice. The **App secret** must be set too: reelay checks every notification's signature with it.
2. In the Meta app, open **Use cases** → **Manage messaging & content on Instagram** → **Customize** →
   **API setup with Unified login** (or **with Instagram login**) → **Configure webhooks**:
   - **Callback URL**: `https://<your host>/webhooks/instagram`
   - **Verify token**: the same string as in step 1.
   - Select **Verify and save**, then subscribe to the **comments** field, and to **messaging_seen**
     for DM read receipts.
3. Reconnect each Instagram account, or wait for the next import (every 6 hours): reelay then subscribes
   the account to the app's webhooks itself (`comments,messaging_seen`, or `comments` alone when Meta
   refuses the messaging field). The logs say `comment webhooks on for @<account>`.

Meta's requirements: the app must be **Live** (published), comment notifications need **Advanced
Access** to `instagram_manage_comments` (App Review, and Business Verification), and the account must be
public. Until then the webhook stays silent and polling answers the comments, as before. Meta retries a
notification for up to 36 hours; a comment is answered once, whichever way it arrives.

**DM read receipts.** With **messaging_seen**, the DM log shows when each person opened the DM sent by a
comment trigger (`dmSeenAt`), and counts the post's DMs: sent, failed, pending and seen. A receipt names
the last message read, so every DM sent to that person before it counts as seen. It needs Advanced Access
to `instagram_manage_messages` (`instagram_business_manage_messages` with Instagram login), and the
account's **Connected tools → Allow access to messages** switch on in the Instagram app, which private
replies already require. DMs sent before this version have no message id stored, so they are matched by
person only.

### YouTube

1. In the [Google Cloud console](https://console.cloud.google.com/), create a project.
2. Under **APIs & Services → Library**, enable the **YouTube Data API v3** and the **YouTube Analytics
   API**.
3. Under **Google Auth Platform** (the OAuth consent screen), configure the app as **External** and add
   these scopes: `youtube.upload`, `youtube.readonly`, `yt-analytics.readonly` and `youtube.force-ssl`.
   Then choose a publishing status:
   - **Testing**: add your Google account as a test user. Google expires test users' authorizations
     after **7 days**, so you would have to reconnect every week.
   - **In production** without verification: Google shows an "unverified app" warning on the consent
     screen, which you can pass for your own accounts, and the authorization does not expire.
     Verification is needed only beyond 100 users.
4. Under **Clients**, create an OAuth client of type **Web application**. Add the redirect URI from
   reelay's Settings page (`<public base URL>/oauth/youtube/callback`; `http://localhost:8090/...` works
   for a local install).
5. In reelay, open **Settings → YouTube** and paste the client ID and client secret.
6. Open **Accounts → Connect a YouTube account**, pick the channel and grant every permission.

Notes:

- A Short is a vertical or square video of up to 3 minutes. reelay checks this before scheduling.
- The default quota is 100 uploads per day per project, plus 10,000 units per day for the other calls.
  When the quota runs out, reelay waits until midnight Pacific time, when it resets. You can ask Google
  for more through the YouTube API audit and quota extension form.
- YouTube Analytics lags 48 to 72 hours. Until then a reading only has the public counters, and the
  retention curve appears from D+3.

### TikTok

reelay publishes to TikTok as an **inbox draft**. The video lands in the creator's TikTok inbox, and you
open the notification, add the caption (shown on the post page) and post it from the app. reelay then
follows the draft through the API until TikTok gives the public video, and measures it from there. You
never paste a link.

1. On [developers.tiktok.com](https://developers.tiktok.com/), create an app under **Manage apps**.
2. Add the products **Login Kit**, **Content Posting API** and **Display API**. Request the scopes
   `user.info.basic`, `user.info.profile`, `video.upload` and `video.list`.
3. In **Login Kit**, add the redirect URI from reelay's Settings page
   (`https://<your host>/oauth/tiktok/callback`; TikTok requires HTTPS).
4. Note the **Client key** and **Client secret**.
5. Get the app approved:
   - TikTok reviews apps before they can be used outside a sandbox. The review needs a public website
     with a privacy policy and terms, and a demo video of each scope.
   - Until then, you can test in a **sandbox** with up to 10 target users.
6. In reelay, open **Settings → TikTok** and paste the client key and client secret.
7. Open **Accounts → Connect a TikTok account**.

Notes:

- TikTok allows at most 5 pending inbox drafts per 24 hours per account. When that cap is hit, reelay
  waits instead of failing.
- The Display API only sees **public** videos and gives no watch time, retention or comments. A private
  draft is not measured.
- reelay watches a draft for 7 days. After that, if the video was never posted, it stops looking.
- Access tokens last 2 hours and the refresh token rotates on every refresh. reelay handles both.

## Use it

### Web dashboard

- **Overview**: the upcoming publications, the top posts of the last 7 days, the open alerts and the
  unanswered comments.
- **Stats**: each account at a glance (followers and their change over 7 days, median views at 24 h,
  posts over 3× that median, views gained per day), then every live post with its views, reach, skip
  rate, average watch time, likes, comments, shares and saves in % of views, trigger DMs sent, and its
  views at H+2, H+24 and D+3 as a multiple of its account's median at the same age. Filter by account,
  period and trial reels; sort by any column.
- **Watch**: follow an account (username and an optional niche), the followed accounts with their
  median and its shift, then the posts at ×3, ×5 or ×10 their account's median, the flops, and what each
  group shares. Filter by multiple, period and niche.
- **Posts**: create, schedule, cancel and retry posts. A post page shows its publications, the views
  over time, the retention curve when there is one, every metric reading, the comments and the comment
  triggers. The views over time are drawn by age against the account's median curve.
- **Accounts**: connect accounts, set a per-account cadence, and import the posts already published
  (**Import posts**, also done on its own).
- **Comments**: answer or ignore comments.
- **Alerts**: throttling, expired authorizations and failed publications.
- **Settings**: platform credentials and the defaults for publishing and monitoring.

### MCP (for AI agents)

The MCP server is at `/mcp` (streamable HTTP). The **MCP** page of the dashboard
(`/mcp-guide`) gives the exact command for your install, for example:

```sh
claude mcp add --transport http reelay http://localhost:8090/mcp --header "Authorization: Bearer $REELAY_ACCESS_TOKEN"
```

Tools:

- **Media**: `upload_media` (from a URL, a path on the reelay machine or base64), `list_media`,
  `delete_media`
- **Posts**: `create_post`, `update_post`, `cancel_post`, `delete_post`, `get_post`, `list_posts`,
  `retry_publication`, `register_manual_publication`
- **Accounts**: `list_platforms`, `list_accounts`, `set_account_cadence`, `check_cadence`,
  `import_published_posts`, `get_account_history`
- **Stats**: `list_publications`, `get_publication_metrics`, `refresh_metrics`, `get_retention_curve`,
  `top_posts`, `compare_publications`, `get_accounts_overview` (followers, views gained per day, median
  at 24 h), `list_post_stats` (each post against its account's median at H+2, H+24 and D+3),
  `get_views_curve` (a post's views by age against its account's median curve)
- **Comments**: `list_comments`, `poll_comments` (read a publication's comments now, and say why a
  read failed), `list_unanswered_comments`, `reply_to_comment`, `ignore_comment`
- **Comment triggers**: `create_comment_trigger`, `list_comment_triggers`,
  `set_comment_trigger_active`, `delete_comment_trigger`, `get_dm_log` (who opened each DM, and the
  counts per post)
- **Account watch**: `follow_account`, `unfollow_account`, `list_followed_accounts`,
  `account_snapshot` (an account's followers over time and each post against its median at equal age),
  `find_outliers` (the posts to look at, the flops, and what each group shares), `get_video` (a watched
  post from its link, with every reading)
- **Alerts and settings**: `list_alerts`, `acknowledge_alert`, `get_settings`

### REST API

Everything the dashboard does is under `/api`, as JSON. For example:

```sh
curl -H "Authorization: Bearer $REELAY_ACCESS_TOKEN" localhost:8090/api/publications
curl -H "Authorization: Bearer $REELAY_ACCESS_TOKEN" "localhost:8090/api/stats/compare?platform=tiktok&ageHours=24"
curl -H "Authorization: Bearer $REELAY_ACCESS_TOKEN" "localhost:8090/api/stats/posts?accountId=1&trialOnly=true"
```

The `client` module is a typed Kotlin Multiplatform client for this API. Any request that changes data
and comes from a browser on another site is refused.

### Posts already published

reelay measures every post of a connected account, not only the ones it published:

- **When.** The import runs as soon as an account is connected (its whole history), then every 6 hours
  (only what is new). **Accounts → Import posts**, the `import_published_posts` MCP tool or
  `POST /api/accounts/{id}/import` run it right away.
- **What.** Each post found becomes a post with an *Imported* publication (caption and link from the
  platform, no video file in reelay). Posts reelay knows already are never imported twice.
  - Instagram: every media of the account (reels, photos, carousels).
  - TikTok: the public videos (the Display API lists nothing else).
  - YouTube: the public Shorts. The Data API has no "is a Short" field, so a public video of 3 minutes
    or less counts as one.
- **Stats.** The platforms only give today's totals, not the past: the growth curve of an old post
  starts at its import. From then on it is read every 24 hours (**Settings → Monitoring → Refresh
  metrics every**), and recent posts also get the age checkpoints.
- **Follow-up.** The **Last import** column of **Accounts** (and `lastImportAt`, `lastImportError` in the
  API and `list_accounts`) tells when the posts were last imported, or why the latest import failed.
- **Comments.** Imported posts have no comment trigger, so no automatic DM is ever sent on their
  comments. Comments are read on posts younger than the comment window of the settings.

## Development

The stack is Kotlin, Ktor, Exposed, Flyway, MySQL or H2, RabbitMQ and Koin. The modules follow Clean
Architecture:

| Module | Contents |
|---|---|
| `domain` | Models, repository and service interfaces, use cases (all the logic), tested with fakes |
| `infrastructure` | Database, RabbitMQ, media storage, secret sealing, the platform adapters |
| `presentation` | Ktor routes (REST and web), the MCP tools and the FreeMarker templates; routes only coordinate use cases |
| `api` | The REST resources and request/response types, shared with the client |
| `client` | Typed Kotlin client for the REST API |
| `app` | The runnable server |

Each platform is a `PlatformAdapter` that declares its capabilities. The use cases check those
capabilities before calling the adapter, and every platform error becomes a typed `PlatformException`
(auth expired, rate limited, temporary, rejected). Tokens never appear in logs or error messages.

```sh
./gradlew jvmTest test     # every test (the infrastructure tests use Testcontainers, so Docker must run)
```

## License

[Apache License 2.0](LICENSE).
