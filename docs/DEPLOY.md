# Deploying Darli Ai

Darli Ai is a Next.js 16 App Router app. It needs no database to boot, but a
Supabase table makes state durable and an access code keeps a public URL from
becoming an open proxy to your token quota.

## 1. Vercel (5 minutes)

```bash
git clone https://github.com/AlefLucifer/grokdesk
cd grokdesk
npm install
npm run dev          # verify locally first
```

**Dashboard route**

1. [vercel.com/new](https://vercel.com/new/clone?repository-url=https://github.com/AlefLucifer/grokdesk) → import the repo.
2. Framework preset: **Next.js** (auto-detected). Build command `next build`, output `.next`. Root directory: repo root.
3. Add environment variables (Production + Preview):

| Key | Value |
| --- | --- |
| `FREEMODEL_API_KEY` | your FreeModel token |
| `ANYMODEL_API_KEY` | your AnyModel token |
| `APP_SECRET` | `openssl rand -hex 32` |
| `CRON_SECRET` | another random string |
| `ACCESS_CODE` | a code you share with users (recommended) |
| `SUPABASE_URL` | `https://xxxx.supabase.co` (optional) |
| `SUPABASE_SERVICE_ROLE_KEY` | service role key (optional) |

4. Deploy. Open the URL, unlock with `ACCESS_CODE`, then **Settings → Providers** to confirm both providers show **Ready** and a model count.

**CLI route**

```bash
npm i -g vercel
vercel link
vercel env add FREEMODEL_API_KEY production
vercel env add ANYMODEL_API_KEY production
vercel env add APP_SECRET production
vercel env add ACCESS_CODE production
vercel --prod
```

## 2. Durable storage with Supabase

Vercel functions are ephemeral. Without Supabase, per-visitor data (connectors,
skills, workspace, schedules, usage) lives in `/tmp` and can disappear on a cold
start.

1. Create a project at [supabase.com](https://supabase.com).
2. SQL editor → run [`supabase/schema.sql`](../supabase/schema.sql).
3. Project Settings → API → copy **Project URL** and **service_role** key.
4. Add both to Vercel, redeploy.

Settings → Deployment & runtime should show **Durable (Supabase)**.

> The service role key bypasses RLS. Only the server uses it; never expose it with `NEXT_PUBLIC_`.

## 3. Cron / 24/7 automations

`vercel.json`:

```json
{ "crons": [{ "path": "/api/cron", "schedule": "0 6 * * *" }] }
```

- Vercel sends `Authorization: Bearer $CRON_SECRET` automatically when the env var exists.
- Each window runs up to 3 due schedules; extra runs wait for the next window.
- On Hobby, functions cap at 60s — a single automation is one non-streaming completion with ~1.8k output tokens, comfortably inside.
- Test locally:

```bash
curl -H "Authorization: Bearer $CRON_SECRET" http://localhost:3000/api/cron
```

### 15-minute cron without a Pro plan (Supabase pg_cron)

Supabase can tick the deployment for you. In the SQL editor:

```sql
create extension if not exists pg_cron with schema extensions;
create extension if not exists pg_net with schema extensions;

select cron.schedule(
  'grokdesk-automations',
  '*/15 * * * *',
  $$
  select net.http_get(
    url := 'https://YOUR-APP.vercel.app/api/cron',
    headers := jsonb_build_object('Authorization', 'Bearer YOUR_CRON_SECRET'),
    timeout_milliseconds := 60000
  );
  $$
);
```

`select * from cron.job;` confirms it is scheduled and `select * from net._http_response order by id desc limit 5;` shows the responses. The cron endpoint returns `{ ok, ran, results }`.

**Hobby plan:** Vercel only allows one cron run per day, so `vercel.json` ships a daily schedule. Alternatives for a 15-minute cadence:

- the bundled GitHub Actions workflow `.github/workflows/darli-ai-cron.yml` — set repo secrets `DARLI_AI_CRON_URL` (e.g. `https://grokdesk.vercel.app`) and `CRON_SECRET` (the same value as the Vercel env var), or
- an external scheduler (cron-job.org, EasyCron) hitting `/api/cron` with `Authorization: Bearer $CRON_SECRET`.

On a VPS, call the endpoint every 15 minutes with systemd/cron:

```cron
*/15 * * * * curl -fsS -H "Authorization: Bearer $CRON_SECRET" https://your-domain/api/cron >/dev/null
```

## 4. Provider notes

- Both `freemodel.in/v1` and `anymodel.org/v1` are OpenAI-compatible. Use the **Base URL** field if the provider gives you a regional or proxy URL.
- **Automatic failover** retries on the second provider for 429/5xx/network failures before anything is streamed. A `status` warning appears in the UI when it happens.
- **Sync models** hits `/v1/models`. If a provider only exposes chat completions, leave the curated fallback catalog — requests still work by typing a model id.
- Some gateways reject `stream_options` or `tool_choice`; the client retries once automatically without them.
- Microsoft/Claude reasoning fields are shown as a collapsible "Reasoning" trace.
- Studio picks image/video models from the synced `/v1/models` catalog and calls `/v1/images/generations` or `/v1/videos` (with job polling). `IMAGE_MODEL` / `VIDEO_MODEL` are optional fallbacks. If the provider rejects media, the code engine (model SVG/HTML or procedural) takes over and the response says so.
- Search works keyless through DuckDuckGo, and upgrades automatically to Tavily, Serper or Google Programmable Search (`GOOGLE_API_KEY` + `GOOGLE_CSE_ID`).

## 5. MCP servers

Connectors → **Add MCP server**.

```
URL:     https://your-mcp-host/mcp
Headers: {"Authorization":"Bearer sk-…"}
```

Darli Ai performs:

1. `POST initialize` (protocol `2025-03-26`)
2. `notifications/initialized`
3. `tools/list`
4. per-call `tools/call` with the stored session id

Requirements: Streamable HTTP transport, `Accept: application/json, text/event-stream`. Private and loopback addresses are blocked; for local development set `ALLOW_INSECURE_MCP=1`.

## 6. Custom domain + sharing

- Add the domain in Vercel → Domains, then set `ACCESS_CODE`.
- The app keeps everything per-browser (`gd.sid` in localStorage). Sharing a URL does **not** share chats, files or connected services.
- To hand someone their own workspace, just send them the URL + access code.

## 7. Troubleshooting

| Symptom | Cause / fix |
| --- | --- |
| `No API key for FreeModel` | Key missing in env and Settings. Demo Engine remains available. |
| `401 Invalid API key` | Wrong token, or provider expects no `Bearer` prefix (use Base URL of a compatible proxy). |
| `404 Endpoint or model not found` | Sync models; use an exact id from `/v1/models`. |
| `402 Out of credits` | Provider quota exhausted — switch provider in the model picker. |
| Connector shows **error** | The summary states the real API message; check token scopes (GitHub: `repo`, `read:user`; Vercel: account token; Supabase: PAT). |
| `Access code required` | Set `ACCESS_CODE`; unlock in the UI. To remove, delete the env var and redeploy. |
| Files disappear after a while | Storage is `/tmp`. Configure Supabase. |
| Cron never runs | `vercel.json` must be at repo root; `CRON_SECRET` must match; check Vercel → Cron Jobs logs. |
| TLS error calling GitHub locally | Sandbox/proxy with a private CA → `NODE_EXTRA_CA_CERTS=/etc/ssl/certs/ca-certificates.crt npm run dev`. Never disable TLS verification. |
| Video download is empty | Keep the tab visible while recording; the canvas must exist in the scene. |

## 8. Local production check

```bash
npm run typecheck
npm run build
npm start
node scripts/e2e.mjs http://localhost:3000
```

The smoke suite is idempotent and uses a throwaway session id. It cleans up the
automation it creates; workspace files from the run stay under that session only.
