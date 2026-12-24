import { NextRequest } from "next/server";
import { json, bad, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { listProviders, resolveProvider, updateProvider, providerRecords } from "@/lib/server/state";
import { fetchModels } from "@/lib/providers/client";
import { normalizeModels } from "@/lib/providers/catalog";
import { storageMode } from "@/lib/server/kv";
import { mask } from "@/lib/server/secrets";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const providers = await listProviders(sid);
  const stored = await providerRecords(sid);
  const masked: Record<string, string> = {};
  for (const [id, rec] of Object.entries(stored)) if (rec.apiKey) masked[id] = "•••• saved";
  return json({ providers, storage: storageMode(), masked });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: {
    action?: "save" | "test" | "sync" | "toggle";
    id?: string;
    apiKey?: string;
    baseUrl?: string;
    enabled?: boolean;
  };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  if (!body.id) return bad("id is required");
  const provider = await resolveProvider(sid, body.id);
  if (!provider) return bad("Unknown provider");

  const action = body.action ?? "save";

  if (action === "toggle" && body.enabled !== undefined) {
    const providers = await updateProvider(sid, body.id, { enabled: body.enabled });
    return json({ providers, message: body.enabled ? "Enabled" : "Disabled" });
  }

  if (action === "save") {
    const providers = await updateProvider(sid, body.id, {
      apiKey: body.apiKey?.trim() || undefined,
      baseUrl: body.baseUrl?.trim() || undefined,
    });
    return json({ providers, message: "Saved" });
  }

  // test / sync — hit /models with the key (saved or inline)
  const key = body.apiKey?.trim() || provider.apiKey;
  if (!key) return bad("Add an API key first", 400);
  const baseUrl = (body.baseUrl?.trim() || provider.baseUrl).replace(/\/$/, "");
  try {
    const raw = await fetchModels(baseUrl, key);
    const models = normalizeModels(raw);
    if (!models.length) throw new Error("Provider returned no usable models");
    await updateProvider(sid, body.id, {
      models,
      synced: Date.now(),
      lastError: null,
      ...(body.apiKey ? { apiKey: body.apiKey.trim() } : {}),
      ...(body.baseUrl ? { baseUrl } : {}),
    });
    const providers = await listProviders(sid);
    return json({
      providers,
      models,
      message: `Connected · ${models.length} models`,
      key: mask(key),
    });
  } catch (err) {
    const message = (err as Error).message || "Connection failed";
    await updateProvider(sid, body.id, { lastError: message });
    const providers = await listProviders(sid);
    return json({ providers, error: message }, { status: 502 });
  }
}
