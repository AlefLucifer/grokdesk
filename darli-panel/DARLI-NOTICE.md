# Darli Panel — notice of modification

**Darli Panel** is a modified version of **CFPilot** (`github.com/xmwengxing/CFPilot`,
version `0.88.0`), used under the terms of the GNU Affero General Public License v3.0
(`LICENSE`, unchanged).

- Upstream copyright: `CFPilot Contributors`. All rights not granted by AGPL-3.0 are reserved.
- Fork prepared: 2026-12-27
- Reproducible build of the fork: `python3 tools/darli_rebrand.py` (idempotent; run it again
  after merging an upstream release)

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
4. **Persian layer** — `packages/ui/src/i18n-fa.ts` plus a runtime overlay add `fa` strings and
   right-to-left layout to the panel without touching the 10 000-line renderer.

## Source availability (AGPL-3.0 §13)

Darli Panel is offered as a network service by its operator. The complete corresponding source —
including this fork's changes and the scripts above — is available at the repository the panel
was deployed from. If you interact with a hosted instance and cannot find the source, ask the
operator for a written offer; AGPL entitles you to it.

## Warranty

None. Both upstream and this fork are provided without warranty of any kind, as stated in
`LICENSE`.
