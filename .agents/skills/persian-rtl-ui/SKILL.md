---
name: persian-rtl-ui
description: Use when building or changing any PatoghBot UI — Persian RTL typography, Dastkhat font, amber/plum-black liquid-glass palette, mobile-first layout, and the Studio-base rule.
---

# PatoghBot Persian RTL UI

## The base rule
The site base **is** the Studio new UI. Missing features are added in that
style; the old UI is never recolored and passed off as new (that shipped once
and was reverted the same night). Keep Studio's own additions — the owner
judges them on the live site; do not delete them during a port. Existing
data is never wiped by a UI change. Mockup first, owner approval, then apply.

## Palette and feel
- Plum-black background `#0C0A12`, amber `#F5B544` / light `#FFC966`, violet
  `#8B7CF6` as ambient accent only, warm white `#F4F1EA`, warm grey
  `#A79F92`. Roughly 80% dark/glass, 15% neutrals, ~5% amber.
- Green only for live/success semantics, red only for errors.
- Beautiful, modern, minimal, liquid-glass. High detail but minimal — no
  generic bento-card filler, no half-empty pages, no invented demo data in a
  real account.
- Name it «اتاق کنترل», never «کاکپیت». Control lives inside the dashboard,
  not fully separated from it. Sidebar is flat, not grouped.

## Persian typography
- Font: **Dastkhat** (self-hosted, already integrated — do not rework the
  font pipeline). Full RTL layout; numbers/dates Jalali where user-facing.
- Prefer Persian words over Arabic loanwords; greet with «درود», never
  «سلام». Error messages in plain Persian that say what actually failed —
  never a fake «ذخیره شد».
- Watch the classic RTL bugs: mirrored icons that should not mirror,
  LTR islands for URLs/handles/numbers, punctuation jumping to the wrong
  end, mixed Persian/English command names (`!تلگرام` and `!telegram` both
  work), and text alignment in chat-like lists.
- JS regex `\b` is ASCII-only and never matches after a Persian word; use
  `(?=$|\s)` after Persian alternatives.

## Mobile and embedded surfaces
- Mobile optimization is required, not an afterthought: check every surface
  at phone width, screenshot desktop + mobile before shipping.
- OBS dock / Telegram Mini App / overlays have no browser chrome: every
  button needs an obvious way back; a settings button once trapped a live
  streamer mid-stream. Walk every entry point there and back.
- The dock is a private write-capable monitor (holder can post as the
  streamer): keep its link private and rotatable, never expose it in UI
  samples or screenshots with a real token.
- Seasonal themes (e.g. Yalda) respect the server flag/admin toggle and
  auto-off date, and never appear on the dock/overlay.

## Honesty in UI
- No fabricated data: empty states are honest, unavailable stats say so,
  demo/sample content never leaks into a real account, and no real person's
  handle/ID appears as an example anywhere.
- A success message appears only after the server confirms persistence;
  failed saves show the real error and keep the user's input.
