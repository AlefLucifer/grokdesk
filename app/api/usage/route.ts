import { NextRequest } from "next/server";
import { json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { getUsage } from "@/lib/server/state";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const events = await getUsage(sid);
  const since = Date.now() - 86400000;
  const today = events.filter((e) => e.at >= since);
  const sum = (list: typeof events, key: "promptTokens" | "completionTokens" | "savedTokens") =>
    list.reduce((n, e) => n + (e[key] || 0), 0);
  return json({
    events: events.slice(0, 60),
    today: {
      requests: today.length,
      promptTokens: sum(today, "promptTokens"),
      completionTokens: sum(today, "completionTokens"),
      savedTokens: sum(today, "savedTokens"),
      total: sum(today, "promptTokens") + sum(today, "completionTokens"),
    },
    allTime: {
      requests: events.length,
      promptTokens: sum(events, "promptTokens"),
      completionTokens: sum(events, "completionTokens"),
      savedTokens: sum(events, "savedTokens"),
    },
  });
}
