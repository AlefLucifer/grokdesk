---
name: builder-prompt-checklist
description: Use before starting any PatoghBot batch, prompt, or merge — diff the plan against the standing list so decided items (hidden admin, Yalda, badge rules, closed widgets) are never forgotten, and audit the returned build against the same list.
---

# Builder Prompt Checklist (PatoghBot)

Forgotten items are this project's recurring failure: a batch once shipped
without the hidden admin and Yalda elements the owner had already decided.
Run this checklist before writing a prompt/plan and again on the result.

## Build the standing list first
Collect every decided rule that still applies. Current standing list:
- Privacy: no real handle/ID as sample/fixture/demo; no private data or
  Khamseh on the site; directory data runtime-only in admin.
- Widgets + song queue closed («درحال ساخت»); OBS token URLs untouched.
- Donofa bare-key rule (server prepends `Api `, strip if pasted, trim).
- Base UI = Studio new UI, amber/plum-black, liquid-glass, Dastkhat,
  «اتاق کنترل»; keep Studio additions; never wipe existing data.
- Hidden key-only admin, no site link. Yalda theme: admin toggle, auto-off
  after Yalda, not on dock/overlay.
- Badge rules: owner excluded/never badged; login ≠ streamer tick; guest
  streamer purple badge; bot excluded from directory/points/leaderboards.
- Full-scope persistent login; identity rule for command vs human messages.
- No prices on site; Free/Pro launch, Ultra deferred; parked features stay
  parked.
- Surfaces that must not break: OBS dock (every entry point has a way back),
  overlays, song player, Telegram Mini App, widget token URLs.
- Finishing steps: branch (never direct main), tests, screenshots, live
  round-trip checks, report what was verified and what was not.

## Diff the plan against the list, item by item
- Mark each item: present, deliberately out of scope, or missing.
- Add every missing item in concrete terms — exact section, behaviour, and
  acceptance check — not a general reminder.
- When replacing a surface, state the base to build on and say plainly that
  recoloring the old surface does not count.
- State what must be preserved (data, settings, token URLs, Studio additions
  the owner has not judged yet) and what must not be deleted.
- Start only when no standing item is left unmarked; keep the marked list
  with the task so the audit reuses it.

## Locate the returned build before auditing
- Fetch the remote and list every branch, including builder-prefixed ones,
  sorted by latest commit. Name the exact branch/commit carrying the change.
- Never claim "nothing arrived" from `main` or a stale clone alone. When the
  owner says the builder pushed, fetch again and check the named branch
  before replying it is missing.

## Audit the returned build against the same list
- Compare item by item before merging or deploying anything live.
- Open the exact surfaces named; confirm each section exists in the new style
  and works with real data. Confirm preserved data/settings still match.
- Report missing/broken items by name and send them back as a follow-up
  instead of quietly dropping them. Keep unjudged builder additions and list
  them for the owner instead of deleting them.
- Watch for scope creep that breaks standing rules (e.g. reopening closed
  widgets, a forced-login gate that breaks the Mini App/dock) — revert those
  parts, keep the rest.

## Report honestly
- Name the checklist source, exact branch/commit audited, items deliberately
  left out, and the audit result. Say what is verified and what is untested.
- When the owner names a forgotten item, own it, add it to the standing list
  at once, and re-diff the next plan against the updated list.
