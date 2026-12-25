import { NextRequest } from "next/server";
import { json, bad, sessionId, authorized, unauthorized } from "@/lib/server/session";
import {
  activateProviderKey,
  addProviderKey,
  listProviders,
  providerKeyCandidates,
  providerRecords,
  removeProviderKey,
  resetProviderKeyUsage,
  resolveProvider,
  setProviderKeyLimit,
  updateProvider,
} from "@/lib/server/state";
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
  for (const [id, rec] of Object.entries(stored)) {
    if (rec.apiKey || rec.apiKeys?.length) masked[id] = `${rec.apiKeys?.length || 1} saved`;
  }
  return json({ providers, storage: storageMode(), masked });
}

type ProviderAction =
  | "save"
  | "test"
  | "sync"
  | "toggle"
  | "key_add"
  | "key_remove"
  | "key_activate"
  | "key_limit"
  | "key_reset";

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: {
    action?: ProviderAction;
    id?: string;
    apiKey?: string;
    baseUrl?: string;
    enabled?: boolean;
    keyId?: string;
    label?: string;
    limitTokens?: number | null;
  };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  if (!body.id) return bad("id is required");
  const action = body.action ?? "save";

  if (action === "key_add") {
    if (!body.apiKey?.trim()) return bad("API key is required");
    try {
      const keyId = await addProviderKey(sid, body.id, body.apiKey, {
        label: body.label,
        limitTokens: typeof body.limitTokens === "number" ? body.limitTokens : undefined,
        activate: true,
      });
      const candidates = await providerKeyCandidates(sid, body.id);
      return json({
        providers: await listProviders(sid),
        keyId,
        message: candidates.length > 1 ? `Key added · ${candidates.length} keys available for failover` : "Key added",
      });
    } catch (err) {
      return bad((err as Error).message || "Could not add key");
    }
  }

  if (action === "key_remove") {
    if (!body.keyId) return bad("keyId is required");
    await removeProviderKey(sid, body.id, body.keyId);
    return json({ providers: await listProviders(sid), message: "Key removed" });
  }

  if (action === "key_activate") {
    if (!body.keyId) return bad("keyId is required");
    try {
      await activateProviderKey(sid, body.id, body.keyId);
      return json({ providers: await listProviders(sid), message: "Active key updated" });
    } catch (err) {
      return bad((err as Error).message || "Could not activate key");
    }
  }

  if (action === "key_reset") {
    if (!body.keyId) return bad("keyId is required");
    await resetProviderKeyUsage(sid, body.id, body.keyId);
    return json({ providers: await listProviders(sid), message: "Key counters reset" });
  }

  if (action === "key_limit") {
    if (!body.keyId) return bad("keyId is required");
    try {
      await setProviderKeyLimit(sid, body.id, body.keyId, body.limitTokens ?? null);
      return json({ providers: await listProviders(sid), message: body.limitTokens ? "Token limit saved" : "Token limit removed" });
    } catch (err) {
      return bad((err as Error).message || "Could not save limit");
    }
  }

  const provider = await resolveProvider(sid, body.id);
  if (!provider) return bad("Unknown provider");

  if (action === "toggle" && body.enabled !== undefined) {
    const providers = await updateProvider(sid, body.id, { enabled: body.enabled });
    return json({ providers, message: body.enabled ? "Enabled" : "Disabled" });
  }

  if (action === "save") {
    if (body.apiKey?.trim()) {
      try {
        await addProviderKey(sid, body.id, body.apiKey, { label: body.label, activate: true });
      } catch (err) {
        if (!/already saved/i.test((err as Error).message)) return bad((err as Error).message);
      }
    }
    if (body.baseUrl?.trim()) await updateProvider(sid, body.id, { baseUrl: body.baseUrl.trim() });
    return json({ providers: await listProviders(sid), message: "Saved" });
  }

  // test / sync — add an inline key first so it can be tested immediately
  if (body.apiKey?.trim()) {
    try {
      await addProviderKey(sid, body.id, body.apiKey, { activate: true });
    } catch (err) {
      if (!/already saved/i.test((err as Error).message)) return bad((err as Error).message);
    }
  }
  const active = await resolveProvider(sid, body.id);
  const key = active.apiKey;
  if (!key) {
    const keys = await providerKeyCandidates(sid, body.id);
    return bad(
      keys.length
        ? "No usable API key — every saved key is disabled or at its token limit."
        : "Add an API key first",
      400
    );
  }
  const baseUrl = (body.baseUrl?.trim() || active.baseUrl).replace(/\/$/, "");
  try {
    const raw = await fetchModels(baseUrl, key);
    const models = normalizeModels(raw);
    if (!models.length) throw new Error("Provider returned no usable models");
    await updateProvider(sid, body.id, {
      models,
      synced: Date.now(),
      lastError: null,
      ...(body.baseUrl ? { baseUrl } : {}),
    });
    const providers = await listProviders(sid);
    return json({
      providers,
      models,
      message: `Connected · ${models.length} models · key ${active.keyLabel || active.keyId}`,
      key: mask(key),
    });
  } catch (err) {
    const message = (err as Error).message || "Connection failed";
    await updateProvider(sid, body.id, { lastError: message });
    const providers = await listProviders(sid);
    return json({ providers, error: message }, { status: 502 });
  }
}
