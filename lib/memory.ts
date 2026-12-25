import "server-only";
import { addMemory, getMemories } from "@/lib/server/state";
import type { MemoryItem } from "@/lib/types";

const MAX_ITEMS = 3;
const MAX_CHARS = 400;

function clean(value: string) {
  return value
    .replace(/\s+/g, " ")
    .replace(/^[\s:,،؛;\-–—]+/, "")
    .replace(/[\s,،؛;]+$/, "")
    .replace(/(?:است|هست)$/, "")
    .trim()
    .slice(0, MAX_CHARS);
}

/**
 * Explicit memory cues. These are deterministic on purpose: the model should
 * not have to remember to call a tool, and chat mode has no tools at all.
 */
const CUE_PATTERNS: RegExp[] = [
  /\b(?:remember(?: that)?|keep in mind(?: that)?|don'?t forget(?: that)?|from now on|going forward)\b[\s:,،\-–—]*([^.!?\n]{4,400})/gi,
  /(?:یادت باشه|یادت باشد|به خاطر بسپار|فراموش نکن|از این به بعد|از حالا به بعد)\s*[:،,؛\-–—]?\s*([^.؟!\n]{4,400})/g,
];

const NAME_PATTERNS: RegExp[] = [
  /\bmy name is\s+([A-Z][\w'-]{1,40}(?:\s+[A-Z][\w'-]{1,40})?)/gi,
  /\bi(?:'m| am)\s+([A-Z][\w'-]{1,40})\b/gi,
  /(?:اسمم|اسم من)\s*[:،]?\s*([^،.,!?\n]{2,50})/g,
];

const PREFERENCE_PATTERNS: RegExp[] = [
  /\b(?:i prefer|i like|i usually|i always use|my (?:stack|timezone|language) is)\s+(.{3,240})/gi,
  /(?:من\s+)?(?:ترجیح می‌دهم|دوست دارم|معمولاً|همیشه استفاده می‌کنم)\s+(.{3,240})/g,
];

function matches(text: string, patterns: RegExp[], limit: number) {
  const found: string[] = [];
  for (const re of patterns) {
    re.lastIndex = 0;
    let match: RegExpExecArray | null;
    while ((match = re.exec(text))) {
      const item = clean(match[1] || "");
      if (item.length < 2) continue;
      if (/^(what|who|when|where|why|how|چی|کی|کجا|چرا|چطور)\b/i.test(item)) continue;
      found.push(item);
      if (found.length >= limit) return found;
    }
  }
  return found;
}

function candidates(text: string) {
  const found: string[] = [];
  for (const cue of matches(text, CUE_PATTERNS, MAX_ITEMS)) found.push(cue);
  if (found.length < MAX_ITEMS) {
    for (const name of matches(text, NAME_PATTERNS, 1)) found.push(`User's name is ${name}`);
  }
  if (found.length < MAX_ITEMS) {
    for (const preference of matches(text, PREFERENCE_PATTERNS, MAX_ITEMS - found.length)) {
      found.push(`User preference: ${preference}`);
    }
  }
  return [...new Set(found)].slice(0, MAX_ITEMS);
}

/** Save explicit "remember X" statements and stable profile facts. */
export async function captureMemories(sid: string, text: string): Promise<MemoryItem[]> {
  if (!text || text.length > 12_000) return [];
  const existing = await getMemories(sid);
  const seen = new Set(existing.map((m) => m.text.toLowerCase().replace(/\s+/g, " ").trim()));
  const saved: MemoryItem[] = [];
  for (const value of candidates(text)) {
    const key = value.toLowerCase().replace(/\s+/g, " ").trim();
    if (seen.has(key)) continue;
    seen.add(key);
    const item: MemoryItem = {
      id: `m_${Date.now().toString(36)}${Math.random().toString(36).slice(2, 5)}`,
      text: value,
      createdAt: Date.now(),
    };
    await addMemory(sid, item);
    saved.push(item);
  }
  return saved;
}
