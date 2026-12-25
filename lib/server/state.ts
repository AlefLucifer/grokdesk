import "server-only";
import { kvGet, kvSet } from "./kv";
import { decrypt, encrypt, mask } from "./secrets";
import {
  FALLBACK_MODELS,
  PROVIDER_SEEDS,
  publicProvider,
  type ProviderSeed,
} from "@/lib/providers/catalog";
import type {
  Connector,
  ConnectorType,
  MemoryItem,
  ProviderInfo,
  ProviderKeyInfo,
  Schedule,
  Skill,
  StudioJob,
  UsageEvent,
  WorkspaceFile,
} from "@/lib/types";
import { estimateTokens } from "@/lib/tokens";
import { langFromPath } from "@/lib/utils";
import { BUILTIN_SKILLS } from "@/lib/skills/catalog";

const K = {
  providers: (s: string) => `s:${s}:providers`,
  connectors: (s: string) => `s:${s}:connectors`,
  skills: (s: string) => `s:${s}:skills`,
  schedules: (s: string) => `s:${s}:schedules`,
  workspace: (s: string) => `s:${s}:workspace`,
  memory: (s: string) => `s:${s}:memory`,
  usage: (s: string) => `s:${s}:usage`,
  usageDay: (s: string) => `s:${s}:usage:day`,
  settings: (s: string) => `s:${s}:settings`,
  studioJobs: (s: string) => `s:${s}:studio_jobs`,
};

interface StoredProviderKey {
  id: string;
  apiKey: string;
  label?: string;
  enabled?: boolean;
  limitTokens?: number;
  usedTokens?: number;
  requests?: number;
  images?: number;
  lastError?: string;
  cooldownUntil?: number;
  quota?: {
    limitTokens?: number;
    remainingTokens?: number;
    resetAt?: number;
    updatedAt?: number;
  };
}

interface StoredProvider {
  id: string;
  /** Legacy single key. Migrated into apiKeys on the next key edit. */
  apiKey?: string;
  apiKeys?: StoredProviderKey[];
  activeKeyId?: string;
  envQuota?: StoredProviderKey["quota"];
  baseUrl?: string;
  enabled?: boolean;
  models?: { id: string }[];
  synced?: number;
  lastError?: string;
}

interface LiveProviderKey {
  id: string;
  apiKey: string;
  label: string;
  source: ProviderKeyInfo["source"];
  enabled: boolean;
  limitTokens?: number;
  usedTokens: number;
  requests: number;
  images: number;
  lastError?: string;
  cooldownUntil?: number;
  quota?: StoredProviderKey["quota"];
}

const seed = (id: string): ProviderSeed | undefined => PROVIDER_SEEDS.find((p) => p.id === id);

// Provider records are read-modify-write. Usage logging and quota headers can
// land at the same moment, so serialise mutations per session inside this
// instance instead of losing one of the two updates.
const providerLocks = new Map<string, Promise<unknown>>();
function withProviderLock<T>(sid: string, fn: () => Promise<T>): Promise<T> {
  const previous = providerLocks.get(sid) || Promise.resolve();
  const run = previous.then(fn, fn);
  providerLocks.set(sid, run.catch(() => {}));
  return run;
}

function newKeyId() {
  return `k_${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
}

function hardExhausted(k: LiveProviderKey, now = Date.now()) {
  if (k.limitTokens !== undefined && k.usedTokens >= k.limitTokens) return true;
  const q = k.quota;
  if (q?.remainingTokens !== undefined && q.remainingTokens <= 0 && (!q.resetAt || q.resetAt > now)) return true;
  return false;
}

/** Stored keys first, then the env key, then the legacy single key. */
function liveProviderKeys(rec: StoredProvider, s: ProviderSeed): LiveProviderKey[] {
  const keys: LiveProviderKey[] = [];
  for (const k of rec.apiKeys || []) {
    const apiKey = decrypt(k.apiKey);
    if (!apiKey) continue;
    keys.push({
      id: k.id,
      apiKey,
      label: k.label?.trim() || `Key ${keys.length + 1}`,
      source: "stored",
      enabled: k.enabled !== false,
      limitTokens: k.limitTokens,
      usedTokens: k.usedTokens ?? 0,
      requests: k.requests ?? 0,
      images: k.images ?? 0,
      lastError: k.lastError,
      cooldownUntil: k.cooldownUntil,
      quota: k.quota,
    });
  }
  const envKey = s.envKey ? process.env[s.envKey] : undefined;
  if (envKey) {
    keys.push({
      id: "env",
      apiKey: envKey,
      label: `${s.envKey} (environment)`,
      source: "env",
      enabled: true,
      usedTokens: 0,
      requests: 0,
      images: 0,
      quota: rec.envQuota,
    });
  }
  if (rec.apiKey) {
    const legacy = decrypt(rec.apiKey);
    if (legacy) {
      keys.push({
        id: "legacy",
        apiKey: legacy,
        label: "Primary key",
        source: "legacy",
        enabled: true,
        usedTokens: 0,
        requests: 0,
        images: 0,
      });
    }
  }
  return keys;
}

function activeLiveKey(keys: LiveProviderKey[], preferred?: string): LiveProviderKey | null {
  const now = Date.now();
  const enabled = keys.filter((k) => k.enabled && !hardExhausted(k, now));
  if (!enabled.length) return null;
  const preferredKey = preferred ? enabled.find((k) => k.id === preferred) : null;
  const ready = enabled.filter((k) => !k.cooldownUntil || k.cooldownUntil <= now);
  if (preferredKey && (!preferredKey.cooldownUntil || preferredKey.cooldownUntil <= now)) return preferredKey;
  return ready[0] || preferredKey || enabled[0];
}

function keyInfo(k: LiveProviderKey, activeId?: string): ProviderKeyInfo {
  const now = Date.now();
  const manualRemaining = k.limitTokens !== undefined ? Math.max(0, k.limitTokens - k.usedTokens) : undefined;
  const providerRemaining =
    k.quota?.remainingTokens !== undefined && (!k.quota.resetAt || k.quota.resetAt > now)
      ? k.quota.remainingTokens
      : undefined;
  const remaining =
    manualRemaining !== undefined && providerRemaining !== undefined
      ? Math.min(manualRemaining, providerRemaining)
      : manualRemaining ?? providerRemaining;
  return {
    id: k.id,
    label: k.label,
    masked: mask(k.apiKey),
    source: k.source,
    enabled: k.enabled,
    active: k.id === activeId,
    usedTokens: k.usedTokens,
    requests: k.requests,
    images: k.images,
    limitTokens: k.limitTokens,
    remainingTokens: remaining,
    quotaLimitTokens: k.quota?.limitTokens,
    quotaResetAt: k.quota?.resetAt,
    quotaUpdatedAt: k.quota?.updatedAt,
    lastError: k.lastError,
    cooldownUntil: k.cooldownUntil && k.cooldownUntil > now ? k.cooldownUntil : undefined,
  };
}

export async function providerRecords(sid: string): Promise<Record<string, StoredProvider>> {
  return (await kvGet<Record<string, StoredProvider>>(K.providers(sid))) ?? {};
}

export async function listProviders(sid: string): Promise<ProviderInfo[]> {
  const stored = await providerRecords(sid);
  const usage = await getUsage(sid);
  const usageByKey = new Map<string, { tokens: number; requests: number; images: number }>();
  for (const e of usage) {
    if (!e.keyId) continue;
    const id = `${e.providerId}:${e.keyId}`;
    const row = usageByKey.get(id) || { tokens: 0, requests: 0, images: 0 };
    row.tokens += (e.promptTokens || 0) + (e.completionTokens || 0);
    row.requests++;
    if (e.kind === "image" || e.kind === "video") row.images++;
    usageByKey.set(id, row);
  }
  return PROVIDER_SEEDS.filter((s) => s.id !== "demo").map((s) => {
    const rec = stored[s.id] || {};
    const envBase = s.envBase ? process.env[s.envBase] : undefined;
    const keys = liveProviderKeys(rec, s);
    const active = activeLiveKey(keys, rec.activeKeyId);
    const infos = keys.map((k) => {
      const info = keyInfo(k, active?.id);
      const measured = usageByKey.get(`${s.id}:${k.id}`);
      if (measured && info.source !== "stored") {
        info.usedTokens = Math.max(info.usedTokens, measured.tokens);
        info.requests = Math.max(info.requests, measured.requests);
        info.images = Math.max(info.images, measured.images);
        if (info.limitTokens !== undefined) {
          const manual = Math.max(0, info.limitTokens - info.usedTokens);
          info.remainingTokens = info.remainingTokens === undefined ? manual : Math.min(info.remainingTokens, manual);
        }
      }
      return info;
    });
    return publicProvider(s, {
      apiKey: active?.apiKey,
      baseUrl: rec.baseUrl || envBase || s.baseUrl,
      enabled: rec.enabled ?? true,
      models: rec.models as never,
      synced: rec.synced,
      lastError: rec.lastError,
      keys: infos,
      activeKeyId: active?.id,
    });
  });
}

export async function resolveProvider(sid: string, id: string) {
  const stored = await providerRecords(sid);
  const s = seed(id) || seed("freemodel")!;
  const rec = stored[s.id] || {};
  const allKeys = liveProviderKeys(rec, s);
  const active = activeLiveKey(allKeys, rec.activeKeyId);
  const baseUrl = (rec.baseUrl || (s.envBase && process.env[s.envBase]) || s.baseUrl).replace(/\/$/, "");
  return {
    id: s.id,
    name: s.name,
    kind: s.kind,
    baseUrl,
    apiKey: active?.apiKey || "",
    keyId: active?.id,
    keyLabel: active?.label,
    enabled: rec.enabled ?? true,
    hasKey: s.kind === "demo" ? true : Boolean(active?.apiKey),
    keyCount: allKeys.length,
    keysExhausted: allKeys.length > 0 && !active,
  };
}

/** Every usable key for a provider, active first. Used for media retry. */
export async function providerKeyCandidates(
  sid: string,
  id: string
): Promise<{ id: string; apiKey: string; label: string }[]> {
  const stored = await providerRecords(sid);
  const s = seed(id);
  if (!s) return [];
  const rec = stored[s.id] || {};
  const keys = liveProviderKeys(rec, s);
  const active = activeLiveKey(keys, rec.activeKeyId);
  const now = Date.now();
  return keys
    .filter((k) => k.enabled && !hardExhausted(k, now))
    .sort((a, b) => {
      if (a.id === active?.id) return -1;
      if (b.id === active?.id) return 1;
      const ac = a.cooldownUntil && a.cooldownUntil > now ? 1 : 0;
      const bc = b.cooldownUntil && b.cooldownUntil > now ? 1 : 0;
      return ac - bc;
    })
    .map((k) => ({ id: k.id, apiKey: k.apiKey, label: k.label }));
}

export async function updateProvider(
  sid: string,
  id: string,
  patch: { apiKey?: string; baseUrl?: string; enabled?: boolean; models?: unknown[]; synced?: number; lastError?: string | null }
) {
  const stored = await providerRecords(sid);
  const rec = stored[id] || { id };
  if (patch.apiKey !== undefined && patch.apiKey !== "") rec.apiKey = encrypt(patch.apiKey.trim());
  if (patch.apiKey === "") delete rec.apiKey;
  if (patch.baseUrl !== undefined) rec.baseUrl = patch.baseUrl.trim().replace(/\/$/, "");
  if (patch.enabled !== undefined) rec.enabled = patch.enabled;
  if (patch.models !== undefined) rec.models = patch.models as { id: string }[];
  if (patch.synced !== undefined) rec.synced = patch.synced;
  if (patch.lastError !== undefined) rec.lastError = patch.lastError ?? undefined;
  stored[id] = rec;
  await kvSet(K.providers(sid), stored);
  return listProviders(sid);
}

function migrateLegacyKey(rec: StoredProvider) {
  if (!rec.apiKey) return;
  const plain = decrypt(rec.apiKey);
  rec.apiKeys = rec.apiKeys || [];
  if (plain && !rec.apiKeys.some((k) => decrypt(k.apiKey) === plain)) {
    rec.apiKeys.push({
      id: "legacy",
      apiKey: rec.apiKey,
      label: "Primary key",
      enabled: true,
      usedTokens: 0,
      requests: 0,
      images: 0,
    });
  }
  delete rec.apiKey;
  if (!rec.activeKeyId) rec.activeKeyId = "legacy";
}

export async function addProviderKey(
  sid: string,
  id: string,
  apiKey: string,
  opts: { label?: string; limitTokens?: number; activate?: boolean } = {}
) {
  const stored = await providerRecords(sid);
  const rec = stored[id] || { id };
  migrateLegacyKey(rec);
  rec.apiKeys = rec.apiKeys || [];
  const clean = apiKey.trim().slice(0, 4096);
  if (!clean) throw new Error("API key is empty");
  if (rec.apiKeys.some((k) => decrypt(k.apiKey) === clean)) throw new Error("That key is already saved");
  if (rec.apiKeys.length >= 8) throw new Error("A provider can hold at most 8 keys — remove one first");
  const item: StoredProviderKey = {
    id: newKeyId(),
    apiKey: encrypt(clean),
    label: (opts.label?.trim() || `Key ${rec.apiKeys.length + 1}`).slice(0, 60),
    enabled: true,
    limitTokens: opts.limitTokens && opts.limitTokens > 0 ? Math.floor(opts.limitTokens) : undefined,
    usedTokens: 0,
    requests: 0,
    images: 0,
  };
  rec.apiKeys.push(item);
  if (!rec.activeKeyId || opts.activate) rec.activeKeyId = item.id;
  stored[id] = rec;
  await kvSet(K.providers(sid), stored);
  return item.id;
}

export async function removeProviderKey(sid: string, id: string, keyId: string) {
  const stored = await providerRecords(sid);
  const rec = stored[id];
  if (!rec) return;
  if (keyId === "legacy") delete rec.apiKey;
  rec.apiKeys = (rec.apiKeys || []).filter((k) => k.id !== keyId);
  if (rec.activeKeyId === keyId) rec.activeKeyId = rec.apiKeys[0]?.id;
  stored[id] = rec;
  await kvSet(K.providers(sid), stored);
}

export async function activateProviderKey(sid: string, id: string, keyId: string) {
  const stored = await providerRecords(sid);
  const rec = stored[id];
  if (!rec) return;
  const allowed = keyId === "env" || (rec.apiKeys || []).some((k) => k.id === keyId) || (keyId === "legacy" && rec.apiKey);
  if (!allowed) throw new Error("Key not found");
  rec.activeKeyId = keyId;
  stored[id] = rec;
  await kvSet(K.providers(sid), stored);
}

export async function resetProviderKeyUsage(sid: string, id: string, keyId: string) {
  await withProviderLock(sid, async () => {
    const stored = await providerRecords(sid);
    const key = stored[id]?.apiKeys?.find((k) => k.id === keyId);
    if (!key) return;
    key.usedTokens = 0;
    key.requests = 0;
    key.images = 0;
    key.lastError = undefined;
    key.cooldownUntil = undefined;
    key.quota = undefined;
    await kvSet(K.providers(sid), stored);
  });
}

export async function setProviderKeyLimit(sid: string, id: string, keyId: string, limitTokens: number | null) {
  const stored = await providerRecords(sid);
  const rec = stored[id];
  const key = rec?.apiKeys?.find((k) => k.id === keyId);
  if (!rec || !key) throw new Error("Only saved keys can have a token limit");
  key.limitTokens = limitTokens && limitTokens > 0 ? Math.floor(limitTokens) : undefined;
  stored[id] = rec;
  await kvSet(K.providers(sid), stored);
}

/** Mark one key failed and move the provider to the next usable key. */
export async function rotateProviderKey(
  sid: string,
  id: string,
  failedKeyId?: string,
  reason = "Key failed"
) {
  const nextId = await withProviderLock(sid, async () => {
    const stored = await providerRecords(sid);
    const rec = stored[id];
    if (!rec) return null;
    const s = seed(id);
    if (!s) return null;
    rec.apiKeys = rec.apiKeys || [];
    const failed = failedKeyId ? rec.apiKeys.find((k) => k.id === failedKeyId) : null;
    if (failed) {
      failed.lastError = reason.slice(0, 240);
      failed.cooldownUntil = Date.now() + 90_000;
    }
    const now = Date.now();
    const keys = liveProviderKeys(rec, s).filter(
      (k) => k.id !== failedKeyId && k.enabled && !hardExhausted(k, now)
    );
    const next = keys.find((k) => !k.cooldownUntil || k.cooldownUntil <= now) || keys[0];
    if (next) {
      rec.activeKeyId = next.id;
      if (next.source === "stored") {
        const storedNext = rec.apiKeys.find((k) => k.id === next.id);
        if (storedNext) storedNext.cooldownUntil = undefined;
      }
    }
    stored[id] = rec;
    await kvSet(K.providers(sid), stored);
    return next?.id || null;
  });
  if (!nextId) return null;
  return resolveProvider(sid, id);
}

export async function recordProviderKeyFailure(
  sid: string,
  id: string,
  keyId: string | undefined,
  reason: string
) {
  if (!keyId || keyId === "env") return;
  await withProviderLock(sid, async () => {
    const stored = await providerRecords(sid);
    const key = stored[id]?.apiKeys?.find((k) => k.id === keyId);
    if (!key) return;
    key.lastError = reason.slice(0, 240);
    key.cooldownUntil = Date.now() + 90_000;
    await kvSet(K.providers(sid), stored);
  });
}

/** Persist quota headers from a provider so the UI can show real remaining tokens. */
export async function recordProviderQuota(sid: string, id: string, keyId: string | undefined, headers: Headers) {
  if (!keyId) return;
  const pick = (...names: string[]) => {
    for (const n of names) {
      const raw = headers.get(n);
      if (raw !== null && raw !== "") {
        const value = Number(raw);
        if (Number.isFinite(value)) return value;
      }
    }
    return undefined;
  };
  const limitTokens = pick("x-ratelimit-limit-tokens", "x-ratelimit-tokens-limit", "ratelimit-limit-tokens");
  const remainingTokens = pick(
    "x-ratelimit-remaining-tokens",
    "x-ratelimit-tokens-remaining",
    "ratelimit-remaining-tokens"
  );
  if (limitTokens === undefined && remainingTokens === undefined) return;
  const reset = headers.get("x-ratelimit-reset-tokens") || headers.get("x-ratelimit-reset-requests");
  let resetAt: number | undefined;
  // A gateway that says "0 remaining" without a reset time should recover
  // after a short cooldown instead of being disabled forever.
  if (remainingTokens === 0 && !reset) resetAt = Date.now() + 300_000;
  if (reset) {
    const secs = /^([\d.]+)s$/.exec(reset);
    const mins = /^([\d.]+)m$/.exec(reset);
    const asNumber = Number(reset);
    resetAt =
      Date.now() +
      (secs ? Number(secs[1]) * 1000 : mins ? Number(mins[1]) * 60_000 : Number.isFinite(asNumber) ? asNumber * 1000 : 0);
  }
  await withProviderLock(sid, async () => {
    const stored = await providerRecords(sid);
    const rec = stored[id];
    if (!rec) return;
    if (keyId === "env") {
      rec.envQuota = {
        limitTokens: limitTokens ?? rec.envQuota?.limitTokens,
        remainingTokens: remainingTokens ?? rec.envQuota?.remainingTokens,
        resetAt: resetAt ?? rec.envQuota?.resetAt,
        updatedAt: Date.now(),
      };
      stored[id] = rec;
      await kvSet(K.providers(sid), stored);
      return;
    }
    const key = rec.apiKeys?.find((k) => k.id === keyId);
    if (!key) return;
    key.quota = {
      limitTokens: limitTokens ?? key.quota?.limitTokens,
      remainingTokens: remainingTokens ?? key.quota?.remainingTokens,
      resetAt: resetAt ?? key.quota?.resetAt,
      updatedAt: Date.now(),
    };
    await kvSet(K.providers(sid), stored);
  });
}

/* ─────────────────────────── connectors ─────────────────────────── */

export async function getConnectors(sid: string): Promise<Connector[]> {
  return (await kvGet<Connector[]>(K.connectors(sid))) ?? [];
}

export async function getConnector(sid: string, id: string) {
  return (await getConnectors(sid)).find((c) => c.id === id);
}

export async function saveConnector(sid: string, connector: Connector) {
  const all = await getConnectors(sid);
  const i = all.findIndex((c) => c.id === connector.id);
  if (i >= 0) all[i] = connector;
  else all.push(connector);
  await kvSet(K.connectors(sid), all);
  return all;
}

export async function deleteConnector(sid: string, id: string) {
  const all = (await getConnectors(sid)).filter((c) => c.id !== id);
  await kvSet(K.connectors(sid), all);
  return all;
}

export function sealedConnector(type: ConnectorType, name: string, config: Record<string, string>): Connector {
  const sealed: Record<string, string> = {};
  for (const [k, v] of Object.entries(config)) {
    sealed[k] = /token|secret|key|password|authorization/i.test(k) ? encrypt(v) : v;
  }
  return {
    id: `${type}_${Math.random().toString(36).slice(2, 10)}`,
    type,
    name,
    config: sealed,
    status: "unverified",
    createdAt: Date.now(),
  };
}

export function openConfig(c: Connector): Record<string, string> {
  const out: Record<string, string> = {};
  for (const [k, v] of Object.entries(c.config)) {
    out[k] = /token|secret|key|password|authorization/i.test(k) ? decrypt(v) : v;
  }
  return out;
}

/* ─────────────────────────── skills ─────────────────────────── */

export async function getSkills(sid: string): Promise<Skill[]> {
  const states = (await kvGet<Record<string, { enabled: boolean; pinned?: boolean }>>(K.skills(sid))) ?? {};
  const custom = (await kvGet<Skill[]>(`s:${sid}:skills:custom`)) ?? [];
  const merged: Skill[] = [...BUILTIN_SKILLS, ...custom].map((s) => ({
    ...s,
    enabled: states[s.id]?.enabled ?? s.enabled,
    pinned: states[s.id]?.pinned ?? s.pinned ?? false,
    tokens: estimateTokens(s.instructions),
  }));
  return merged;
}

export async function setSkillEnabled(sid: string, id: string, enabled: boolean) {
  const states = (await kvGet<Record<string, { enabled: boolean; pinned?: boolean }>>(K.skills(sid))) ?? {};
  states[id] = { ...states[id], enabled };
  await kvSet(K.skills(sid), states);
}

export async function setSkillPinned(sid: string, id: string, pinned: boolean) {
  const states = (await kvGet<Record<string, { enabled: boolean; pinned?: boolean }>>(K.skills(sid))) ?? {};
  const prev = states[id] ?? { enabled: true };
  states[id] = { ...prev, pinned };
  await kvSet(K.skills(sid), states);
}

export async function addCustomSkill(sid: string, skill: Skill) {
  const custom = (await kvGet<Skill[]>(`s:${sid}:skills:custom`)) ?? [];
  if (custom.some((s) => s.id === skill.id)) return;
  custom.push(skill);
  await kvSet(`s:${sid}:skills:custom`, custom);
  await setSkillEnabled(sid, skill.id, true);
}

export async function removeSkill(sid: string, id: string) {
  const custom = (await kvGet<Skill[]>(`s:${sid}:skills:custom`)) ?? [];
  await kvSet(`s:${sid}:skills:custom`, custom.filter((s) => s.id !== id));
}

/* ─────────────────────────── workspace ─────────────────────────── */

export type WorkspaceMap = Record<string, WorkspaceFile>;

const MAX_FILES = 240;
const MAX_FILE_BYTES = 3_000_000;
const MAX_TOTAL = 24_000_000;

export async function getWorkspace(sid: string): Promise<WorkspaceMap> {
  return (await kvGet<WorkspaceMap>(K.workspace(sid))) ?? {};
}

export async function listWorkspace(sid: string): Promise<WorkspaceFile[]> {
  const ws = await getWorkspace(sid);
  return Object.values(ws).sort((a, b) => b.updatedAt - a.updatedAt);
}

export function normalizePath(p: string) {
  return p
    .replace(/\\/g, "/")
    .replace(/^\/+/, "")
    .replace(/\.\.(\/|$)/g, "")
    .slice(0, 200) || "untitled.txt";
}

export async function writeWorkspaceFile(
  sid: string,
  path: string,
  content: string,
  meta: { kind?: WorkspaceFile["kind"]; source?: string } = {}
): Promise<WorkspaceFile> {
  const ws = await getWorkspace(sid);
  const clean = normalizePath(path);
  const bytes = Buffer.byteLength(content, "utf8");
  if (bytes > MAX_FILE_BYTES) throw new Error(`File too large (${bytes} bytes > ${MAX_FILE_BYTES})`);
  const total = Object.values(ws).reduce((n, f) => n + f.size, 0);
  if (total + bytes > MAX_TOTAL) {
    // evict oldest non-image? keep it simple: evict oldest
    const oldest = Object.values(ws).sort((a, b) => a.updatedAt - b.updatedAt)[0];
    if (oldest) delete ws[oldest.path];
  }
  if (Object.keys(ws).length >= MAX_FILES && !ws[clean]) throw new Error("Workspace is full — delete a file first.");
  const ext = clean.split(".").pop()?.toLowerCase() ?? "";
  const kind: WorkspaceFile["kind"] =
    meta.kind ??
    (ext === "svg" ? "svg" : ["html", "htm"].includes(ext) ? "html" : ["png", "jpg", "jpeg", "webp", "gif"].includes(ext) ? "image" : ["mp4", "webm", "mov"].includes(ext) ? "video" : "text");
  const file: WorkspaceFile = {
    path: clean,
    content,
    kind,
    language: langFromPath(clean),
    size: bytes,
    createdAt: ws[clean]?.createdAt ?? Date.now(),
    updatedAt: Date.now(),
    source: meta.source,
  };
  ws[clean] = file;
  await kvSet(K.workspace(sid), ws);
  return file;
}

export async function deleteWorkspaceFile(sid: string, path: string) {
  const ws = await getWorkspace(sid);
  delete ws[normalizePath(path)];
  await kvSet(K.workspace(sid), ws);
}

/* ─────────────────────────── studio jobs ─────────────────────────── */

export async function getStudioJobs(sid: string): Promise<StudioJob[]> {
  return (await kvGet<StudioJob[]>(K.studioJobs(sid))) ?? [];
}

export async function getStudioJob(sid: string, id: string) {
  return (await getStudioJobs(sid)).find((j) => j.id === id) ?? null;
}

export async function putStudioJob(sid: string, job: StudioJob) {
  const all = await getStudioJobs(sid);
  const i = all.findIndex((j) => j.id === job.id);
  if (i >= 0) all[i] = job;
  else all.unshift(job);
  // Keep recent history bounded — each job can carry a few KB of code.
  await kvSet(K.studioJobs(sid), all.slice(0, 24));
  return job;
}

export async function patchStudioJob(sid: string, id: string, patch: Partial<StudioJob>) {
  const all = await getStudioJobs(sid);
  const i = all.findIndex((j) => j.id === id);
  if (i < 0) return null;
  const next = { ...all[i], ...patch, updatedAt: Date.now() };
  all[i] = next;
  await kvSet(K.studioJobs(sid), all.slice(0, 24));
  return next;
}

/* ─────────────────────────── schedules ─────────────────────────── */

export async function getSchedules(sid: string): Promise<Schedule[]> {
  return (await kvGet<Schedule[]>(K.schedules(sid))) ?? [];
}

export async function putSchedule(sid: string, s: Schedule) {
  const all = await getSchedules(sid);
  const i = all.findIndex((x) => x.id === s.id);
  if (i >= 0) all[i] = s;
  else all.push(s);
  await kvSet(K.schedules(sid), all);
  return all;
}

export async function deleteSchedule(sid: string, id: string) {
  const all = (await getSchedules(sid)).filter((s) => s.id !== id);
  await kvSet(K.schedules(sid), all);
  return all;
}

/* ─────────────────────────── memory & usage ─────────────────────────── */

export async function getMemories(sid: string): Promise<MemoryItem[]> {
  return (await kvGet<MemoryItem[]>(K.memory(sid))) ?? [];
}

export async function addMemory(sid: string, item: MemoryItem) {
  const all = await getMemories(sid);
  all.unshift(item);
  await kvSet(K.memory(sid), all.slice(0, 80));
}

export async function deleteMemory(sid: string, id: string) {
  const all = (await getMemories(sid)).filter((m) => m.id !== id);
  await kvSet(K.memory(sid), all);
  return all;
}

export async function getUsage(sid: string): Promise<UsageEvent[]> {
  return (await kvGet<UsageEvent[]>(K.usage(sid))) ?? [];
}

function localDayKey(at = Date.now()) {
  const d = new Date(at);
  return `${d.getFullYear()}-${d.getMonth() + 1}-${d.getDate()}`;
}

interface DayUsage {
  day: string;
  tokens: number;
  requests: number;
  images: number;
}

/**
 * Daily total backed by its own small record. Reading the last 1,000 events was
 * both slow and wrong once a session exceeded that many requests, which would
 * silently disable the daily cap.
 */
export async function getDailyUsage(sid: string): Promise<DayUsage> {
  const day = localDayKey();
  const stored = await kvGet<DayUsage>(K.usageDay(sid)).catch(() => null);
  if (stored?.day === day) return stored;
  const events = await getUsage(sid).catch(() => []);
  const today = events.filter((e) => localDayKey(e.at) === day);
  const migrated: DayUsage = {
    day,
    tokens: today.reduce((n, e) => n + (e.promptTokens || 0) + (e.completionTokens || 0), 0),
    requests: today.length,
    images: today.filter((e) => e.kind === "image" || e.kind === "video").length,
  };
  // Persist the migration so the next logUsage call does not reset the day.
  await kvSet(K.usageDay(sid), migrated).catch(() => {});
  return migrated;
}

export async function logUsage(sid: string, event: UsageEvent) {
  const all = await getUsage(sid);
  all.unshift(event);
  await kvSet(K.usage(sid), all.slice(0, 1000));

  await withProviderLock(sid, async () => {
    const day = localDayKey();
    const prev = await kvGet<DayUsage>(K.usageDay(sid)).catch(() => null);
    const daily: DayUsage =
      prev?.day === day
        ? prev
        : { day, tokens: 0, requests: 0, images: 0 };
    daily.tokens += (event.promptTokens || 0) + (event.completionTokens || 0);
    daily.requests += 1;
    if (event.kind === "image" || event.kind === "video") daily.images += 1;
    await kvSet(K.usageDay(sid), daily);

    // Keep per-key counters next to the key so rotation can enforce limits
    // without scanning the full usage log on every request.
    if (!event.keyId || event.keyId === "env") return;
    const stored = await providerRecords(sid);
    const key = stored[event.providerId]?.apiKeys?.find((k) => k.id === event.keyId);
    if (!key) return;
    const tokens = event.promptTokens + event.completionTokens;
    key.usedTokens = (key.usedTokens ?? 0) + tokens;
    key.requests = (key.requests ?? 0) + 1;
    if (event.kind === "image" || event.kind === "video") key.images = (key.images ?? 0) + 1;
    key.lastError = undefined;
    key.cooldownUntil = undefined;
    if (key.limitTokens !== undefined && key.usedTokens >= key.limitTokens) {
      key.cooldownUntil = Date.now() + 24 * 60 * 60 * 1000;
    }
    await kvSet(K.providers(sid), stored);
  });
}

export async function getSettings(sid: string): Promise<Record<string, unknown>> {
  return (await kvGet<Record<string, unknown>>(K.settings(sid))) ?? {};
}

export async function saveSettings(sid: string, settings: Record<string, unknown>) {
  await kvSet(K.settings(sid), settings);
}

export { FALLBACK_MODELS };
