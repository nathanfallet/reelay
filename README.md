# reelay

**Short-video relay** — a self-hosted, agent-friendly tool to publish short videos (Instagram Reels,
YouTube Shorts, TikTok) on as many accounts as you want, measure them over time in one normalized format,
answer their comments, and catch silently throttled accounts. Everything is exposed over a web UI, a REST
API and an **MCP** server, so an AI agent can run the whole publishing loop.

> 🚧 Work in progress. The full documentation lands with the first release; see
> [docs/PLATFORMS.md](docs/PLATFORMS.md) for what each platform's official API allows.

## Quick start

```sh
docker compose up -d     # MySQL 8.4 (:3307) + RabbitMQ (:5673, management :15673)
./gradlew :app:run       # boots on :8090
curl localhost:8090/health   # -> OK
```

Open **http://localhost:8090/settings** and enter your own platform app credentials there: nothing about
the platforms goes into environment variables.
