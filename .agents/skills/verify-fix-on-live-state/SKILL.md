---
name: verify-fix-on-live-state
description: Use when fixing or verifying any PatoghBot bug or save path — before claiming anything is fixed, deployed, or ready. Covers live-state checks, save round-trips, second accounts, first-run onboarding, and exact-commit CI.
---

# Verify a Fix on Live State (PatoghBot)

This project's recurring wound: a save silently fails while the UI says
«ذخیره شد» (channel points, settings/socials, onboarding). Green tests and a
successful deploy are supporting evidence, never proof.

## Check the state that already exists
- Test against data/records that existed before the change, not only a fresh
  record created after it.
- Reopen the original failing case and confirm the symptom is gone there.
- Check counts/lists/totals after the fix: no duplicate, missing, or
  reordered entries (donations can arrive via both WebSocket and polling).

## Check another account
- Repeat from a second existing streamer account, including one with older
  data. The owner account passing proves nothing about other tenants.

## Check the exact surface the user sees
- Open the same page/panel/dock/overlay the user reported; verify the deployed
  bundle is the one serving it before claiming the fix is live.
- Compare what the surface shows with the underlying data; a correct record
  behind a stale display is not fixed. Screenshot desktop + mobile for UI.

## Prove every save round-trips
- Never trust a success toast or optimistic update.
- Change a value, save, refresh/reopen, confirm the same value reads back
  from the server.
- Trigger the downstream thing the value feeds — the chat command, reward
  action, donation alert — and confirm it answers with the new value.
- Confirm every toggle/control actually sends its change to a route that
  exists (a frontend POST with no server route once 404ed behind «ذخیره شد»).
- Inspect the failure path: a server error must surface in plain Persian,
  never be masked as success. Saves must survive the Fly trial restart
  mid-request (retry, then honest error).

## Walk the first run as a brand-new streamer
- Onboard with an account that has no prior registration or manual setup,
  using only steps the product itself surfaces.
- Any manual rescue the product did not surface (registering a chatroom by
  hand, granting a permission) is a bug: fix it or surface it, and name it.
  Remember: chat replies 403 until the streamer runs `/mod PATOGHbot`, and
  `chatroom_id` must be resolved in the streamer's browser (datacenter IPs
  get 403 from Kick).
- Confirm unconfigured items stay silent/disabled while configured ones
  answer (e.g. a social command answers only for networks actually saved).

## Embedded surfaces: walk every entry point there and back
- In the OBS dock, Mini App, and overlays there is no browser chrome: every
  button/link must lead somewhere with an obvious way back. An entry point
  without a visible return path is a trap — remove it or add the way back.
- Walk the exact path a live streamer taps mid-stream, not only a fresh
  login path.

## Replacing a surface
- Screenshot reference and replacement side by side. A recolor/reskin of the
  old UI is a failed replacement even when tests pass; rebuild on the new
  Studio base (see `persian-rtl-ui`).

## Exact commit before "ready"
- Read CI/test status for the exact commit you announce or ship. Failing or
  running CI = not ready, whatever a local run showed.

## Report only what you verified
- Name: existing state checked, second account, exact surface, save
  round-trip + downstream check, brand-new-streamer first run, entry points
  walked, exact-commit CI.
- List each check you could not run as untested. If the owner refutes a
  "fixed" claim, correct it plainly and rerun these checks before reporting
  again. Keep one known failing case as a standing regression check.
