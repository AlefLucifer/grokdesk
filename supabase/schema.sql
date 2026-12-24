-- GrokDesk durable storage
-- Run this in the Supabase SQL editor, then set SUPABASE_URL +
-- SUPABASE_SERVICE_ROLE_KEY in Vercel. Without it, state lives in /tmp.

create table if not exists public.grokdesk_kv (
  key text primary key,
  value jsonb not null,
  updated_at timestamptz not null default now()
);

-- Only the service role touches this table (server-side).
alter table public.grokdesk_kv enable row level security;
revoke all on public.grokdesk_kv from anon, authenticated;

-- Optional housekeeping: keep the last 90 days of rewritten keys.
create index if not exists grokdesk_kv_updated_idx on public.grokdesk_kv (updated_at desc);
