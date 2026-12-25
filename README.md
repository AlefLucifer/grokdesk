# DARLI AI

**A production-grade, multi-model AI workspace — chat, agents, code, media studio, real connectors, 24/7 automations — built to run on Vercel with your own million-token providers.**

One screen for frontier models, one toolbox for the agent, one place for everything it creates.

> **Status:** working app, not a mockup. Every connector calls a real API, the agent executes real tools, artifacts are real files, and the demo engine keeps the whole product usable before you add a single key.

[فارسی →](docs/fa.md) · [Deploy guide](docs/DEPLOY.md) · [Architecture](#architecture) · [Security](#security-model)

---

## What you get

| Area | Capabilities |
| --- | --- |
| **Chat** | Streaming SSE/NDJSON, reasoning traces, markdown + syntax highlighting, attachments (images/text/code), voice input, hands-free voice conversation, read-aloud, edit/regenerate, branches per thread, search, pin, export/import, bilingual UI (EN/FA, full RTL), ⌘K command palette |
| **Modes** | Chat · Agent · Deep Think · Web Search · **Deep Find** · **Google Search** · **Darli Code** — one dropdown that rewires tools, prompt and workspace |
| **Darli Code** | Claude-Code-style workspace: file tree, editor, line diffs, plan checklist, terminal output, project ZIP, agent that reads/writes/verifies |
| **Build** | Scaffold real mobile apps (Expo, Flutter, Capacitor, Kotlin Compose) and games (Canvas, Godot) with APK build paths and one-click project export |
| **Providers** | **FreeModel** (`freemodel.in/v1`) and **AnyModel** (`anymodel.org/v1`) out of the box, plus any OpenAI-compatible base URL. Live model catalog sync from `/v1/models`, per-provider enable/disable, encrypted keys, token accounting |
| **Agent** | Tool-calling loop (4 steps, only when the message asks for an action), visible plan, tool cards with arguments + results, workspace files, JS sandbox, URL fetch, web search, memory, image/video generation, connector tools, MCP tools |
| **Coding** | Complete file creation, inline preview, HTML/SVG sandbox, download, copy, workspace editing |
| **Studio** | **Native image + video** through any synced media model (auto-sync, per-kind picker, manual model id fallback), durable background jobs that survive navigation, plus a code engine (SVG / canvas) with PNG + WebM export |
| **Connectors** | GitHub, Vercel, Supabase, Telegram, Instagram, Notion, Linear, Figma — verified tokens, real API calls — plus **manual MCP servers** (Streamable HTTP, custom headers, tool discovery) |
| **Automations** | Per-visitor scheduled agent runs on Vercel Cron, workspace reports, Telegram delivery, run history |
| **Skills** | 16 built-in craft packs (web design, Tailwind, canvas video, SVG art, direct low-friction answers, agent discipline, token economy, React, API integration, copy/SEO, MCP building, data viz, context economy, APK app/game factories, deep research), **lazy routing** (0 tokens when nothing matches, max 2 skills / 2.5k tokens), pinning, GitHub installer for `SKILL.md` skills, starter pack |
| **Token economy** | Tool gating (simple messages send no schemas and run no tool loop), lazy skill routing, mode-scaled context windows, context compaction, tool-output pruning, stable system prefix, per-reply + daily token ceilings, live usage dashboard |
| **Deploy** | Vercel-native (App Router, route handlers, cron), Supabase KV adapter, optional access gate, no database required to start |

---

## 60-second quickstart

```bash
git clone https://github.com/AlefLucifer/grokdesk
cd grokdesk
npm install
npm run dev        # http://localhost:3000
```

It boots straight into **Demo Engine** — a zero-key local model that exercises the real agent loop, tools and studio. Add a key to use real models:

```bash
cp .env.example .env.local
# FREEMODEL_API_KEY=...        or paste keys in Settings → Providers
```

Then open **Settings → Providers → Save & sync** to pull the provider's live model list.

### Manual test pass (no keys needed)

1. Chat: *“Build a neon landing page and save it as an artifact.”* → watch the agent write `landing.html`.
2. Studio → Video: *“12s teaser for an AI app”* → record → `webm` downloads.
3. Studio → Image: *“synthwave coffee poster”* → export PNG.
4. Skills → **Starter pack** → installs real `SKILL.md` packs from GitHub.
5. Connectors → GitHub → paste a PAT → **Test** → the agent can now read/write repos.
6. Automations → create one → **Run now** → report appears under `automations/`.

A scripted version lives in `scripts/e2e.mjs` (see [Testing](#testing)).

---

## Deploy on Vercel

1. **Import** the repo at [vercel.com/new](https://vercel.com/new/clone?repository-url=https://github.com/AlefLucifer/grokdesk). Framework is detected (Next.js); no build tweaks.
2. **Add environment variables** (Project → Settings → Environment Variables):

   | Variable | Required | Why |
   | --- | --- | --- |
   | `FREEMODEL_API_KEY` | one of the two | Token pool #1 |
   | `ANYMODEL_API_KEY` | one of the two | Token pool #2 |
   | `APP_SECRET` | **yes** | AES-256-GCM key for provider/connector secrets (`openssl rand -hex 32`) |
   | `CRON_SECRET` | recommended | Locks `/api/cron`; Vercel sends it as a Bearer token |
   | `ACCESS_CODE` | public deploys | Optional shared secret; UI prompts once per browser |
   | `SUPABASE_URL` + `SUPABASE_SERVICE_ROLE_KEY` | recommended | Durable storage across cold starts |
   | `GITHUB_TOKEN` | optional | Higher GitHub limits, enables SKILL.md code search |
   | `TAVILY_API_KEY` / `SERPER_API_KEY` / `GOOGLE_API_KEY` + `GOOGLE_CSE_ID` | optional | Grounded search (keyless DuckDuckGo fallback) |
   | `IMAGE_MODEL` | optional | Fallback native image model when Studio has no selection |
   | `VIDEO_MODEL` | optional | Fallback native video model |

3. **Durable storage (optional but recommended):** create a Supabase project, run [`supabase/schema.sql`](supabase/schema.sql), then set the two Supabase envs. Without it, state lives in `/tmp` per instance — fine for a demo, not for production.
4. **Cron:** `vercel.json` schedules `GET /api/cron` once a day (the Vercel Hobby limit). For 15-minute automation, enable the included GitHub Actions workflow (`DARLI_AI_CRON_URL` + `CRON_SECRET` repo secrets) or point cron-job.org at `/api/cron` with the bearer token. Each tick runs up to 3 due schedules.
5. Deploy, open the URL, add your keys via Settings or env.

> CLI alternative: `npm i -g vercel && vercel --prod`, then `vercel env add FREEMODEL_API_KEY`.

Full walkthrough incl. Supabase table, MCP setup and troubleshooting: [`docs/DEPLOY.md`](docs/DEPLOY.md).

---

## Providers

Both endpoints are OpenAI-compatible (`/chat/completions`, `/models`), so Darli Ai talks to them through one hardened client:

- streaming with incremental tool-call argument assembly
- reasoning fields (`reasoning_content` / `reasoning` / `thinking`) surfaced as a collapsible trace
- automatic retry when a gateway rejects `stream_options` or `tool_choice`
- friendly mapping for 400/401/402/403/404/413/429/5xx
- model discovery + heuristic metadata (context window, vision, tools, reasoning)
- automatic failover: if the active key returns 401/402/403/429 (or a quota/credit message), Darli rotates to the next key on that provider and retries before any visible output; if the provider itself is down, it retries on the other configured provider and the UI shows a warning
- multiple keys per provider: add up to 8 labelled keys, set an optional per-key token cap, watch used/remaining tokens and request/image counts, and choose the active key; when a key reaches its cap or provider quota, the next key takes over automatically

Keys are entered in **Settings → Providers** (stored encrypted server-side) or as env vars. They are never returned to the browser — the API only reports masked labels, `hasKey`, `models`, per-key counters and `lastError`.

Proxying another gateway? Set the **Base URL** field on either provider (or add a new OpenAI-compatible provider by editing `PROVIDER_SEEDS` in `lib/providers/catalog.ts`).

**Native media:** Studio lists only media models that actually came back from `/v1/models` (`kind: image` or `video`), classifies media ids even when a gateway labels every model `text`, auto-syncs a keyed provider once, and lets you type a model id manually. It generates through `/images/generations` or the OpenAI-compatible `/videos` + `/videos/{id}` job routes. A selected image model is a promise: Darli retries with other keys/models, and if every attempt fails it reports the provider error and saves **nothing** rather than persisting a placeholder. The deterministic SVG/code engine is only used when you explicitly choose the code engine (or Demo Engine).

**Search modes:** Google Programmable Search, Serper, Tavily, then keyless DuckDuckGo. Deep Find runs multiple query angles, reads the top pages, cross-checks and returns a cited brief. No search key is required to use the product.

---

## The agent toolbox

| Tool | What it does |
| --- | --- |
| `update_plan` | Visible 3–7 step plan the UI renders as a checklist |
| `write_file` / `read_file` / `list_files` / `delete_file` | Shared workspace (per visitor), 3 MB/file, 24 MB total |
| `generate_image` | Real image model → saved image + inline chat preview; on failure it reports why and saves nothing (Demo Engine keeps a clearly-labelled SVG preview) |
| `create_video` | Saves an HTML canvas scene that Studio records to WebM |
| `run_javascript` | `node:vm` sandbox, 2s timeout, no network/fs, console capture |
| `fetch_url` | Public URL → cleaned text, SSRF-guarded |
| `web_search` / `deep_search` | Tavily → Serper → Google CSE → keyless DuckDuckGo; `deep_search` runs multiple query angles and reads top pages |
| `remember` / `recall` | Durable per-visitor memory injected into future system prompts; explicit “remember…” / “my name is…” lines are also captured automatically |
| `github_api`, `vercel_api`, `supabase_api`, `telegram_api`, `instagram_api`, `notion_api`, `linear_graphql`, `figma_api` | Authenticated connector calls (generic + guarded) |
| `mcp_<server>_<tool>` | One tool per discovered MCP tool, called with its own schema |

The loop runs server-side (max 4 steps), streams every step to the client, verifies tool output, and stops cleanly on abort or step-limit.

---

## Connectors

Tokens live encrypted (AES-256-GCM) in the server KV; the model only ever sees tool results. Every save runs a live verification call first.

| Connector | Verification | Agent powers |
| --- | --- | --- |
| **GitHub** | `GET /user` | repos, file read/write (with sha), issues, PRs, search, actions, releases |
| **Vercel** | `GET /v2/user` | projects, deployments, build events, env vars, redeploy |
| **Supabase** | `GET /v1/projects` | Management API, run SQL (`/database/query`), project/tables info |
| **Telegram** | `getMe` | send messages/photos/documents, updates, chat info |
| **Instagram** | Graph `me` | media list, create container, publish, insights |
| **Notion** | `users/me` | search, database query, create/append pages & blocks |
| **Linear** | GraphQL `viewer` | issues, projects, teams, comments |
| **Figma** | `GET /v1/me` | file tree, nodes, comments |
| **MCP** | `initialize` → `tools/list` | any Model Context Protocol server, per-tool schemas, custom headers |

**Skills that matter:** built-in Context Economy Pro, APK App Factory, APK Game Studio and Deep Research Operator ship enabled (eligible, still lazily routed). The starter pack imports the first 8 skills from each curated repo: Anthropic skills, Matt Pocock's skills, Vercel agent skills, the 82-skill game-dev pack (including Game Loop), mobile app design, UX/UI design systems, the MCP servers playbook and context-engineering collections.

**Adding MCP:** Connectors → *Add MCP server* → URL + optional headers JSON. Darli Ai performs the Streamable HTTP handshake, sends `notifications/initialized`, lists tools, stores tool names, and exposes each one to the agent. Private/loopback addresses are blocked (SSRF guard) unless `ALLOW_INSECURE_MCP=1` in development.

OAuth-only services (e.g. Google Workspace) are intentionally not faked — use their token endpoints or an MCP server that wraps them.

---

## Skills

Skills are instruction packs that can be added to the system prompt. They are **lazy**: being enabled only makes a skill *eligible*, it is not injected on every message. On each request the router scores enabled skills against the current text (English and Persian aliases) and injects a skill only when it is **pinned**, explicitly passed via `skillIds`, or scores ≥ 50 (tag match 60, name word 30, repo word 30, description +10). Nothing matching means **zero skill tokens**.

The cap is **2 skills / 2,500 tokens** (each instruction file clipped to 6k characters). User-installed repos outrank built-ins and the best skill from each repo is packed first. The Skills header calls `/api/skills?q=…` and shows exactly what would be injected for a query, with `pinned` / `matched` / `in prompt` badges and per-skill token counts.

Built-in: **Arena-grade Web Design**, **Tailwind v4 Craft**, **Video by Code**, **Generative Image Art**, **Direct Mode · Low-Friction Answers**, **Agent Operating Discipline**, **Token Economy**, **React/Next Architecture**, **Connector Playbook**, **Conversion Copy & SEO**, **MCP Server Builder**, **Data Visualization**, **Context Economy Pro**, **APK App Factory**, **APK Game Studio**, **Deep Research Operator**.

- Toggle per skill — *enabled* means “available to the router”, not “always injected”. **Pin** a skill when you want it prioritised on every request; the 2-skill / 2,500-token cap still applies.
- **Install from GitHub**: repo or `SKILL.md` URL. Parses Agent Skills frontmatter; installs up to 8 skill files; falls back to the README as a repo playbook.
- **Discover**: real GitHub code search for `filename:SKILL.md`, enriched with stars, one-click install.
- **Starter pack**: installs Anthropic's skills, curated community packs, the MCP servers playbook and UX/UI design systems in one call (~20s; up to 8 `SKILL.md` files per repo).

---

## Chat images, durable Studio jobs, voice

- **Image model in chat:** pick an image model in the chat header (or composer). The next message renders through `/images/generations`, rotates keys/models on quota or auth errors, shows a `generate_image` tool card, saves the result to the workspace, and renders the image inline in the conversation immediately. A failed generation emits an error and saves no file.
- **Durable Studio jobs:** Studio posts to `/api/studio/jobs` and polls `/api/studio/jobs/{id}`. The job runs server-side under `after()` and writes its output to `studio/…` before finishing, so leaving the page does not cancel or erase it. The last job id lives in `localStorage` and is restored on return; oversized images are re-encoded to WebP with `sharp` so they still persist.
- **Voice conversation:** the waveform button in the composer enables hands-free mode. Speech recognition sends each final transcript, auto-speak reads the reply, then the mic reopens after TTS finishes. Normal mic dictation remains separate. Browser speech recognition needs Chrome/Edge and network access; no extra API key is used.

## Studio (images & video by code)

- **Image**: prompt → SVG (model-written or procedural) → rendered large → **PNG export** at 1600×1600 / 1600×900 / 1600×2400.
- **Video**: prompt → complete HTML canvas scene (1280×720, 30fps, time-based animation) → preview → **record** captures the canvas via `MediaRecorder` and downloads a real `.webm` (up to 18s).
- Everything can be saved to the workspace, which the agent can then reference by path.

Recording is client-side by design: no ffmpeg, no server render farm, works on Vercel's free tier.

---

## 24/7 automations

- Create per-visitor schedules (`15 min` → `24 h`) with a prompt, provider and model.
- `GET /api/cron` (Vercel Cron daily on Hobby, plus a 15-minute Supabase pg_cron tick — see `docs/DEPLOY.md`) runs due schedules, up to 3 per invocation.
- Each run writes `automations/<slug>-<date>.md` to the workspace, stores the last result, increments counters, and pushes a Telegram message if a bot is connected.
- `Run now` executes immediately from the UI.
- Protect the endpoint with `CRON_SECRET` (Vercel automatically sends `Authorization: Bearer $CRON_SECRET`).

---

## Architecture

```
app/
  page.tsx                 chat workspace (composer, threads, artifacts)
  studio/                  image + video lab
  workspace/               file browser + editor
  skills/                  skill library, discover, GitHub install
  connectors/              connection manager + MCP
  tasks/                   automations
  settings/                providers, behaviour, data, deployment
  api/chat                 streaming agent loop (NDJSON)
  api/providers            key storage (multi-key), model sync, health
  api/memory               long-term memory: list, add, forget
  api/connectors           verify/save/delete + MCP tool listing
  api/skills               library, install, discover, starter pack
  api/workspace            file CRUD + binary serving
  api/studio               synchronous image/video generation (scripts)
  api/studio/jobs          durable background image/video jobs (Studio UI)
  api/tasks, api/cron      24/7 scheduler + runner
  api/auth                 optional access gate
lib/
  providers/               OpenAI-compatible client, catalog, demo engine
  connectors/              definitions, HTTP + SSRF guard, real API clients, MCP
  tools/                   agent toolbox + procedural art engine
  server/                  KV adapters, encryption, sessions, per-visitor state
  skills/                  built-in catalog, GitHub installer, discovery
  tasks/                   automation runner
  tokens.ts                estimator + context compaction
components/                shell, palette, composer, messages, artifacts, UI
```

**State model:** per-visitor namespace (`x-gd-session`) → providers, connectors, skills, workspace, memory, usage, schedules, studio jobs. Chats live in the browser (localStorage) and can be exported/imported. KV adapter picks Supabase when configured, else a JSON file in `/tmp` (dev: `./.data`).

---

## Security model

- Provider keys and connector tokens: **AES-256-GCM** at rest (`APP_SECRET`), never sent to the browser or the model.
- Session IDs are bearer-like and generated client-side; use `ACCESS_CODE` on public deployments so the app is not an open proxy to your token quota.
- `/api/cron` requires `CRON_SECRET`.
- SSRF guard blocks loopback/private ranges for MCP and `fetch_url`.
- Connector errors are surfaced with actionable scope hints, not stack traces.
- Rate limit: 40 chat requests/minute per session.
- Workspace caps: 3 MB/file, 24 MB/session, 240 files; context is compacted before it can overflow.
- Sandboxed iframes for generated HTML; JS tool runs in `node:vm` with codegen disabled.
- Note: `sandbox="allow-scripts allow-same-origin"` is used for Studio video recording (it needs canvas access). Treat model-generated HTML as untrusted and avoid pasting secrets into prompts that request HTML.

---

## Token economy

1. **System prefix stability** — static rules first, dynamic workspace/memory last.
2. **Compaction** — history defaults to **8k tokens in Chat, 12k in Agent/Search/Think, 24k in Darli Code** (Settings accepts a number, `0` = automatic). Oversized tool outputs are pruned to head/tail, oldest turns drop while keeping the task anchor, and a visible notice reports tokens saved. Attachments older than the last three prompt-bearing turns are replaced by a one-line note instead of being re-sent as base64.
3. **Lazy skill budget** — no match, no tokens. At most **2** skills / **2,500** tokens are packed, and only for matching or pinned skills. The Skills page reports what matched and why.
4. **Tool gating** — Chat mode and “off” policy send **zero tool schemas** and run no tool loop. In Agent mode, tools are enabled only when the message contains an action verb (English + Persian word-boundary regex) or is longer than 60 words; otherwise the reply is one model call with a visible “no tools needed” status. `Always` in Settings overrides this.
5. **Per-reply and daily ceilings** — defaults are 12k tokens per reply in Chat, 40k in Agent/Search/Think and 60k in Code, with **1,000,000 tokens/day** per session. The loop stops at 4 tool steps or when the budget is reached; going over the daily cap returns HTTP 429 `code:"daily_budget"` before any provider call. Both are adjustable in Settings.
6. **No re-paste** — artifacts go to the workspace; the agent references paths.
7. **Usage ledger** — `/api/usage` + Settings show prompt/completion/saved tokens per request, and per-key used/remaining counters with provider-reported quota when the gateway sends rate-limit headers.
8. **Memory** — explicit durable facts are captured server-side (no tool call required) and the newest **12** are injected when tools are on, **6** for plain chat; manage them in Settings → Long-term memory.
9. **Routing** — switch to a smaller model per thread; automations default to a cheaper model.

**Image cost:** image models bill by output pixels, not by prompt size. Some gateways report a large render as ~200k “tokens” in their usage meter. Darli renders at ~1 megapixel (1024×1024, or 1280×720 / 720×1280 for aspect), shows the provider-reported tokens on the message, checks the daily ledger before each attempt, and **never retries a render after a timeout or 5xx** — those may already be billed, so a blind retry would pay twice. Only definitive pre-render failures (401/402/403/429, 400/404/422) are retried on another key; a failed prompt or exhausted keys surface an error without saving a placeholder.

---

## Testing

```bash
npm run typecheck
npm run build

# against a running server (demo mode needs no keys):
node scripts/e2e.mjs http://localhost:3000
```

The smoke test covers 24 cases: health, auth state, demo streaming + tool execution, simple messages skipping tools, lazy skill routing (0 tokens on a greeting, match on a design prompt, pin/unpin), the daily token cap, artifact creation, workspace read, image/video generation, a durable Studio background job → persisted file, skills discovery/install, task creation + run, and usage accounting.

---

## Honest limitations

- **Demo Engine** is a rule-based stand-in, not an LLM. It exists so the product is fully explorable before keys are added.
- **Native image/video models** depend on your provider exposing those endpoints. AnyModel-style gateways may omit `kind` metadata, so Studio also accepts a manually typed model id. Native failures are surfaced instead of being replaced by placeholder art; use the code engine when you want a deterministic render.
- **Provider-reported remaining quota** is only available when the gateway returns `x-ratelimit-*` headers. Otherwise “remaining” comes from the optional per-key token cap you set in Settings.
- **Voice** uses browser speech APIs (Chrome/Edge/Safari). Server TTS would need a provider endpoint.
- **OAuth flows** for Google/Dropbox-style services aren't included; token-based connectors and MCP are.
- **Scheduled agents** execute one prompt per run (no persistent multi-turn agent session). Vercel Hobby cron runs once/day; use the bundled GitHub Actions workflow or another scheduler for a 15-minute cadence.
- **Persistence on Vercel** needs Supabase (`SUPABASE_URL` + `SUPABASE_SERVICE_ROLE_KEY`); without it the KV layer uses `/tmp`, which is per-instance and ephemeral. Env-var keys are unaffected.
- **Attachments** are inlined into the prompt (text up to 180 KB, images up to 5.5 MB); arbitrary binary parsing (PDF/DOCX) is not built in.

---

## Legacy: the pump.fun trading desk

This repository originally contained **GROK DESK**, a paper-trading multi-agent desk in Python (`grokdesk/`, `neon-racer/`). That work is untouched and documented in [`docs/trading-desk.md`](docs/trading-desk.md). The web app lives alongside it and is what Vercel builds.

## License

MIT.
