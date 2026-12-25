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
  const keyMap = new Map<
    string,
    {
      providerId: string;
      keyId: string;
      keyLabel?: string;
      requests: number;
      images: number;
      promptTokens: number;
      completionTokens: number;
      total: number;
      lastAt: number;
    }
  >();
  for (const e of events) {
    if (!e.keyId) continue;
    const id = `${e.providerId}:${e.keyId}`;
    const row =
      keyMap.get(id) ||
      {
        providerId: e.providerId,
        keyId: e.keyId,
        keyLabel: e.keyLabel,
        requests: 0,
        images: 0,
        promptTokens: 0,
        completionTokens: 0,
        total: 0,
        lastAt: 0,
      };
    row.requests++;
    if (e.kind === "image" || e.kind === "video") row.images++;
    row.promptTokens += e.promptTokens || 0;
    row.completionTokens += e.completionTokens || 0;
    row.total = row.promptTokens + row.completionTokens;
    row.lastAt = Math.max(row.lastAt, e.at);
    keyMap.set(id, row);
  }
  return json({
    byKey: [...keyMap.values()].sort((a, b) => b.lastAt - a.lastAt),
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
