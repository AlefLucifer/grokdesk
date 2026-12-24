---
name: patoghbot-rules
description: Use when making any PatoghBot product, UI, or code decision — the standing hard rules, decided plans, and parked scope that must not be reopened without the owner's explicit order.
---

# PatoghBot Standing Rules

## Product in one breath
Persian Kick streamer bot + control room («اتاق کنترل»), alternative to
BotRix/KickBot. Core advantage: PatoghBot itself needs **no VPN** (Kick and
Telegram are filtered in Iran; the dashboard/dock/overlays open on its own
domain), full Persian RTL, Donofa + Reymit donations together, Jalali dates.

## Hard rules
- **Privacy absolute:** no private chats, personal information, or the
  separate Khamseh bot in the site. No real person's handle/ID as sample,
  example, default, fixture, or demo anywhere. Directory data only at runtime
  from the DB in the admin panel, never hardcoded.
- **Widgets + song queue CLOSED** («درحال ساخت») until the owner says what he
  wants. Do not reopen, redesign, or touch them. Existing OBS widget token
  URLs stay untouched.
- **Donofa key:** streamer enters the bare key only; server prepends `Api `,
  strips it if pasted, trims whitespace. Each streamer has their own key,
  sealed at rest.
- **UI base = Studio new UI** (amber on plum-black, liquid-glass, Dastkhat,
  «اتاق کنترل»). Never a recolor of the old UI. Keep Studio's additions for
  the owner to judge live. Never wipe existing data.
- **Fly/Studio separation:** no firebase/ai.studio trace in the Fly version;
  streamers get only the Fly link.
- **Full-scope first login**, persistent session; re-login prompts are bugs.
- **Identity:** commands only via the `patoghbot` account; human chat only
  from the logged-in streamer/moderator. Moderators get full bot + Mini App.
- **Badges:** owner excluded from streamer list, never badged; login grants
  no streamer tick (real live evidence only); known streamer elsewhere gets
  purple «استریمر مهمان»; bot account excluded from directory/points/
  leaderboards, its commands not executed.
- **Admin is hidden:** key-only, no link anywhere on the site.
- **No prices on the site** until the owner decides pricing. Free + Pro at
  launch; Ultra (AI) deferred until after launch/revenue; OBS before Ultra.
- Support is AI-only (owner decision).
- No secrets in chat/code/files/logs; never ask the owner to paste a key.

## Khamseh boundary
Khamseh is a separate personality/music/TTS bot for one streamer's chat, not
part of this product; its name/data never appears on the site. Event
reactions (donations, raids, gifted subs, follows, streak milestones) belong
to PatoghBot; Khamseh records silently and does not react, and shared
commands are off in Khamseh so nothing is sent twice.

## Parked until after launch and revenue
Full Automation Studio, OBS control, audience CRM, AI copilot/analyst, chat
games, Media Share, Clip Studio, international expansion, Windows app and
Chrome extension (ideas only, undecided). Do not start without an order.

## Current priorities (in order)
1. P0 stability + self-healing onboarding (browser-side chatroom resolution,
   clear `/mod PATOGHbot` step) + save round-trip audit of every save path.
2. Close half-finished gaps: support-ticket POST, Telegram settings
   server-save, server-side raffle winner, real control-room actions
   (pin/delete/timeout, song skip).
3. One clean real-stream week on the five pillars; first real donation
   reaction tested.
4. Rial payment chain: domain → eNamad → gateway (ZarinPal recommended).
5. Beta launch when the five pillars pass, not when a new feature lands.

## Owner style
Short direct Persian; reply short and in Persian. Full permission for
ordinary work — do it, report the result. Verdict with numbers when asked
for an opinion. Say each thing once. Mockup first for UI. Call ChatGPT
«داتس»; greet with «درود» not «سلام» in bot/site text; prefer Persian words.
Remind him of forgotten items. Never pressure the main tester streamer.
