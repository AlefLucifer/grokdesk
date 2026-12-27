# Darli Panel — notice of modification

**Darli Panel** is a modified version of **CFPilot** (`github.com/xmwengxing/CFPilot`,
version `0.88.0`), used under the terms of the GNU Affero General Public License v3.0
(`LICENSE`, unchanged).

- Upstream copyright: `CFPilot Contributors`. All rights not granted by AGPL-3.0 are reserved.
- Fork prepared: 2026-12-27
- Reproducible build of the fork: `npm run fa` (rebrand → console translation → message layer);
  run it again after merging an upstream release.
- Guards: `npm run fa:check` fails on any untranslated visible string, and
  `packages/worker-core/test/panel-fa.test.ts` + `packages/ui/test/darli-fa.test.ts` fail if the
  RTL layer or the message layer is lost. `npm run preview` runs `dist/control.js` locally
  (in-memory storage, nothing sent to Cloudflare) so the console can be reviewed before deploying.

## What was changed

1. **Display branding** — the word `CFPilot` in UI copy, titles, alerts, package metadata and
   docs was replaced with `Darli`. Functional identifiers were deliberately *not* renamed:
   `cfpilot.theme` (localStorage), `cfpilot-mesh-*` (Windows service / tunnel / KV names) and the
   injected bridge types `CFPilotEdgeRelayInstance`, `CFPilotMeshInviteSession`,
   `CFPilotRelayResult`. Renaming those would break existing deployments and the Go/Electron
   host that injects them.
2. **Workspace scope** — `@cfpilot/*` became `@darli/*`.
3. **Brand artwork** — the wordmark in `scripts/brand-wordmark.mjs` is re-vectorised as `DARLI`
   with the tagline `EDGE CONFIG PANEL` (`tools/darli-wordmark.py`), and the palette was
   recoloured (ink `#0F1E2B`, accent `#22C3B6`).
4. **Persian / RTL, control console (Cloudflare Pages)** — `packages/worker-core/src/ui/panel.html`
   is translated in place by `tools/darli-fa-panel.py`, because that file is gzip-inlined into
   `_worker.js` at build time and the browser never receives a second asset to attach to.
   `lang="fa" dir="rtl"`, a Vazirmatn-first font stack and a 38-rule RTL stylesheet layer ship with
   it; monospace blocks (URLs, YAML, config samples) stay left-to-right so they remain copyable.
5. **Persian layer, kernel messages** — the kernel still builds its errors in Chinese, so
   `tools/darli-fa-messages.py` injects an `faMsg()` table at the single point where those strings
   become visible (`toast()` in the console). Unknown text passes through unchanged: a missing
   translation degrades to Chinese, never to a lost error.
6. **Persian layer, desktop / web UI** — `packages/ui/src/darli-fa.js` is a runtime overlay
   (dictionary + productive-shape rules + MutationObserver) so upstream's 10 000-line
   `renderer.ts` stays mergeable; language switches with `localStorage darli.lang` and a
   中文 / فارسی button, defaulting to `fa`.
7. **Daily quota + multi-account pool** — `packages/worker-core/src/quota.ts` and
   `quota-runtime.ts` count bytes that pass the data plane (in-memory, flushed to KV at most
   every 4 MB and 800 writes/day, so the ledger can never starve the panel's own config writes),
   expose the numbers at `/api/v1/quota` and `/__quota`, and — when `failoverEnabled` is on and
   this account is over its daily budget — answer `/sub/<token>` with a 302 to a healthy peer
   account. `dailyGB`, `accountsRaw`, `failoverEnabled` are ordinary `UserConfig` fields, saved
   through the existing `/api/v1/config` path (so they inherit its validation and masking), and
   surfaced on a new 「📡 سهمیه و حساب‌ها」 tab.
8. **Darli Client** — `packages/darli-client/` (`@darli/client`, binary name `darli`): a
   dependency-free Node CLI that keeps the account pool on the user's side, reads the quota
   through `/__quota` or the `Subscription-Userinfo` header, rotates when an account drains,
   follows and reports the panel's 302, and measures real TCP/TLS latency (`bench`). It mirrors
   the server's sticky-then-ordered selection policy so client and panel agree on who is active.
9. **Network coordinates kept upstream** — the kernel release feed, the GitHub repo/asset names
   (`GITHUB_REPO`, `RepoName`, `controlZip`, `dataZip`) and the jsDelivr relay-IP list still point
   at the upstream repository; renaming them turns the self-updater into silent 404s. Repoint them
   in `FIXUPS` once Darli Panel publishes its own releases. Vendored mirrors
   (`packages/edge-relay`, `edge`) are left byte-identical so `scripts/check-edge-relay.mjs` holds.

## Source availability (AGPL-3.0 §13)

Darli Panel is offered as a network service by its operator. The complete corresponding source —
including this fork's changes and the scripts above — is available at the repository the panel
was deployed from. If you interact with a hosted instance and cannot find the source, ask the
operator for a written offer; AGPL entitles you to it.

## Warranty

None. Both upstream and this fork are provided without warranty of any kind, as stated in
`LICENSE`.
