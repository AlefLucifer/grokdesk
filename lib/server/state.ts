import "server-only";
import { kvGet, kvSet } from "./kv";
import { decrypt, encrypt } from "./secrets";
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
  settings: (s: string) => `s:${s}:settings`,
  studioJobs: (s: string) => `s:${s}:studio_jobs`,
};

interface StoredProvider {
  id: string;
  apiKey?: string;
  baseUrl?: string;
  enabled?: boolean;
  models?: { id: string }[];
  synced?: number;
  lastError?: string;
}

const seed = (id: string): ProviderSeed | undefined => PROVIDER_SEEDS.find((p) => p.id === id);

export async function providerRecords(sid: string): Promise<Record<string, StoredProvider>> {
  return (await kvGet<Record<string, StoredProvider>>(K.providers(sid))) ?? {};
}

export async function listProviders(sid: string): Promise<ProviderInfo[]> {
  const stored = await providerRecords(sid);
  return PROVIDER_SEEDS.filter((s) => s.id !== "demo").map((s) => {
    const rec = stored[s.id] || {};
    const envKey = s.envKey ? process.env[s.envKey] : undefined;
    const envBase = s.envBase ? process.env[s.envBase] : undefined;
    return publicProvider(s, {
      apiKey: envKey || (rec.apiKey ? decrypt(rec.apiKey) : undefined),
      baseUrl: rec.baseUrl || envBase || s.baseUrl,
      enabled: rec.enabled ?? true,
      models: rec.models as never,
      synced: rec.synced,
      lastError: rec.lastError,
    });
  });
}

export async function resolveProvider(sid: string, id: string) {
  const stored = await providerRecords(sid);
  const s = seed(id) || seed("freemodel")!;
  const rec = stored[s.id] || {};
  const envKey = s.envKey ? process.env[s.envKey] : undefined;
  const apiKey = envKey || (rec.apiKey ? decrypt(rec.apiKey) : "");
  const baseUrl = (rec.baseUrl || (s.envBase && process.env[s.envBase]) || s.baseUrl).replace(/\/$/, "");
  return {
    id: s.id,
    name: s.name,
    kind: s.kind,
    baseUrl,
    apiKey,
    enabled: rec.enabled ?? true,
    hasKey: s.kind === "demo" ? true : Boolean(apiKey),
  };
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
  const states = (await kvGet<Record<string, { enabled: boolean }>>(K.skills(sid))) ?? {};
  const custom = (await kvGet<Skill[]>(`s:${sid}:skills:custom`)) ?? [];
  const merged: Skill[] = [...BUILTIN_SKILLS, ...custom].map((s) => ({
    ...s,
    enabled: states[s.id]?.enabled ?? s.enabled,
    tokens: estimateTokens(s.instructions),
  }));
  return merged;
}

export async function setSkillEnabled(sid: string, id: string, enabled: boolean) {
  const states = (await kvGet<Record<string, { enabled: boolean }>>(K.skills(sid))) ?? {};
  states[id] = { enabled };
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

export async function getUsage(sid: string): Promise<UsageEvent[]> {
  return (await kvGet<UsageEvent[]>(K.usage(sid))) ?? [];
}

export async function logUsage(sid: string, event: UsageEvent) {
  const all = await getUsage(sid);
  all.unshift(event);
  await kvSet(K.usage(sid), all.slice(0, 400));
}

export async function getSettings(sid: string): Promise<Record<string, unknown>> {
  return (await kvGet<Record<string, unknown>>(K.settings(sid))) ?? {};
}

export async function saveSettings(sid: string, settings: Record<string, unknown>) {
  await kvSet(K.settings(sid), settings);
}

export { FALLBACK_MODELS };
