import { NextRequest } from "next/server";
import { json, sessionId, accessRequired } from "@/lib/server/session";
import { listProviders, getConnectors } from "@/lib/server/state";
import { storageMode } from "@/lib/server/kv";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest) {
  const sid = sessionId(req);
  const [providers, connectors] = await Promise.all([listProviders(sid), getConnectors(sid)]);
  const usableKeys = (p: (typeof providers)[number]) =>
    (p.keys || []).filter((k) => k.enabled && !k.cooldownUntil && k.remainingTokens !== 0).length;
  const connected = providers.filter((p) => p.hasKey && p.enabled && (!p.keys?.length || usableKeys(p) > 0));
  return json({
    ok: true,
    version: "1.0.0",
    time: new Date().toISOString(),
    storage: storageMode(),
    providers: providers.map((p) => ({
      id: p.id,
      name: p.name,
      ready: p.hasKey && p.enabled && (!p.keys?.length || usableKeys(p) > 0),
      models: p.models.length,
      keys: p.keys?.length || 0,
      activeKey: p.activeKeyId,
      lastError: p.lastError,
    })),
    providersReady: connected.length,
    connectors: connectors.map((c) => ({ type: c.type, name: c.name, status: c.status, tools: c.meta?.tools ?? null })),
    keys: {
      demo: true,
      github: Boolean(process.env.GITHUB_TOKEN),
      tavily: Boolean(process.env.TAVILY_API_KEY),
      supabase: storageMode() === "supabase",
      secret: Boolean(process.env.APP_SECRET),
    },
    cron: Boolean(process.env.CRON_SECRET),
    accessRequired: accessRequired(),
  });
}
