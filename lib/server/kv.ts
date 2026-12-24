import "server-only";
import fs from "node:fs/promises";
import path from "node:path";

/**
 * Tiny durable KV.
 *  - Supabase (REST, service role) when configured → survives serverless cold starts.
 *  - JSON file in /tmp (or ./.data locally) otherwise → great for preview/self-host.
 * Values are JSON-serialisable.
 */

const memory = new Map<string, unknown>();
let fileCache: Record<string, unknown> | null = null;
let writeChain: Promise<unknown> = Promise.resolve();

const SUPABASE_URL = process.env.SUPABASE_URL?.replace(/\/$/, "");
const SUPABASE_KEY = process.env.SUPABASE_SERVICE_ROLE_KEY;
export const durable = Boolean(SUPABASE_URL && SUPABASE_KEY);
const TABLE = "grokdesk_kv";

function dataDir() {
  if (process.env.VERCEL) return "/tmp/grokdesk";
  return path.join(process.cwd(), ".data");
}

async function supabaseGet<T>(key: string): Promise<T | null> {
  const url = `${SUPABASE_URL}/rest/v1/${TABLE}?key=eq.${encodeURIComponent(key)}&select=value`;
  const res = await fetch(url, {
    headers: {
      apikey: SUPABASE_KEY!,
      Authorization: `Bearer ${SUPABASE_KEY}`,
    },
    cache: "no-store",
  });
  if (!res.ok) throw new Error(`Supabase read failed (${res.status})`);
  const rows = (await res.json()) as { value: T }[];
  return rows[0]?.value ?? null;
}

async function supabaseSet(key: string, value: unknown) {
  const res = await fetch(`${SUPABASE_URL}/rest/v1/${TABLE}?on_conflict=key`, {
    method: "POST",
    headers: {
      apikey: SUPABASE_KEY!,
      Authorization: `Bearer ${SUPABASE_KEY}`,
      "Content-Type": "application/json",
      Prefer: "resolution=merge-duplicates,return=minimal",
    },
    body: JSON.stringify([{ key, value, updated_at: new Date().toISOString() }]),
    cache: "no-store",
  });
  if (!res.ok) throw new Error(`Supabase write failed (${res.status})`);
}

async function loadFile(): Promise<Record<string, unknown>> {
  if (fileCache) return fileCache;
  try {
    const raw = await fs.readFile(path.join(dataDir(), "kv.json"), "utf8");
    fileCache = JSON.parse(raw) as Record<string, unknown>;
  } catch {
    fileCache = {};
  }
  return fileCache!;
}

async function persistFile() {
  const dir = dataDir();
  try {
    await fs.mkdir(dir, { recursive: true });
    await fs.writeFile(path.join(dir, "kv.json"), JSON.stringify(fileCache ?? {}), "utf8");
  } catch (err) {
    // read-only FS (e.g. serverless) → memory only
    console.warn("[kv] persist skipped:", (err as Error).message);
  }
}

export async function kvGet<T>(key: string): Promise<T | null> {
  if (memory.has(key)) return memory.get(key) as T;
  try {
    if (durable) {
      const v = await supabaseGet<T>(key);
      memory.set(key, v);
      return v;
    }
    const file = await loadFile();
    const v = (file[key] as T) ?? null;
    memory.set(key, v);
    return v;
  } catch (err) {
    console.warn("[kv] get failed:", (err as Error).message);
    return null;
  }
}

export async function kvSet(key: string, value: unknown): Promise<void> {
  memory.set(key, value);
  writeChain = writeChain.then(async () => {
    try {
      if (durable) {
        await supabaseSet(key, value);
      } else {
        const file = await loadFile();
        file[key] = value;
        await persistFile();
      }
    } catch (err) {
      console.warn("[kv] set failed:", (err as Error).message);
    }
  });
  await writeChain;
}

export async function kvDel(key: string): Promise<void> {
  memory.delete(key);
  if (durable) {
    await fetch(`${SUPABASE_URL}/rest/v1/${TABLE}?key=eq.${encodeURIComponent(key)}`, {
      method: "DELETE",
      headers: { apikey: SUPABASE_KEY!, Authorization: `Bearer ${SUPABASE_KEY}` },
    }).catch(() => {});
    return;
  }
  const file = await loadFile();
  delete file[key];
  await persistFile();
}

export function storageMode() {
  return durable ? "supabase" : process.env.VERCEL ? "tmp" : "file";
}
