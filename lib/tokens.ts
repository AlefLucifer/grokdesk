/**
 * Cheap, dependency-free token estimation + context compaction.
 * The estimator is calibrated against cl100k/o200k averages and is deliberately
 * errs high so we never overflow a provider context window.
 */

export function estimateTokens(text: string): number {
  if (!text) return 0;
  const cjk = (text.match(/[\u3040-\u30ff\u3400-\u4dbf\u4e00-\u9fff\uac00-\ud7af]/g) || []).length;
  const persian = (text.match(/[\u0600-\u06FF]/g) || []).length;
  const rest = Math.max(0, text.length - cjk - persian);
  // Persian/Arabic script tokenizes poorly; CJK ~1 token/char, latin ~4 chars/token.
  return Math.ceil(cjk * 1.0 + persian * 0.62 + rest / 4.1) + 1;
}

export function estimateMessageTokens(msg: { content: string; attachments?: { text?: string; dataUrl?: string }[] }) {
  let total = estimateTokens(msg.content) + 4;
  for (const a of msg.attachments ?? []) {
    if (a.text) total += estimateTokens(a.text);
    else if (a.dataUrl) total += 1200; // rough vision cost
  }
  return total;
}

export const CONTEXT_WINDOWS: Record<string, number> = {
  "gpt-5": 400000,
  "gpt-5-mini": 400000,
  "gpt-4.1": 1000000,
  "gpt-4o": 128000,
  "o4-mini": 200000,
  "claude-sonnet-4.5": 200000,
  "claude-opus-4.1": 200000,
  "claude-3.7-sonnet": 200000,
  "gemini-2.5-pro": 1048576,
  "gemini-2.5-flash": 1048576,
  "grok-4": 256000,
  "deepseek-chat": 131072,
  "deepseek-r1": 131072,
  "qwen3-coder": 262144,
  "llama-4-maverick": 1048576,
  "kimi-k2": 262144,
  "gpt-6": 1000000,
  "gpt-6.3": 1000000,
  "claude-opus-5": 1000000,
  "claude-sonnet-5": 1000000,
  "claude-fable": 1000000,
  "gemini-3": 1000000,
  "deepseek-v4": 1000000,
  "glm-5": 1000000,
  "kimi-k3": 256000,
  "qwen4": 1000000,
  default: 128000,
};

export function contextWindow(model: string) {
  if (CONTEXT_WINDOWS[model]) return CONTEXT_WINDOWS[model];
  const key = Object.keys(CONTEXT_WINDOWS).find((k) => model.includes(k));
  return key ? CONTEXT_WINDOWS[key] : CONTEXT_WINDOWS.default;
}

export interface CompactionResult<T> {
  messages: T[];
  dropped: number;
  savedTokens: number;
  summary?: string;
}

/**
 * Sliding-window compaction with tool-output pruning:
 *  1. prune oversized tool payloads (keep head/tail)
 *  2. drop oldest turns until the budget fits, keeping the first user message
 *  3. leave room for the completion
 */
export function compactMessages<T extends { role: string; content: string; attachments?: { text?: string; dataUrl?: string }[] }>(
  messages: T[],
  opts: { budget: number; reserve?: number; maxToolChars?: number }
): CompactionResult<T> {
  const reserve = opts.reserve ?? 2048;
  const maxToolChars = opts.maxToolChars ?? 4000;
  const budget = Math.max(2048, opts.budget - reserve);

  const cloned: T[] = messages.map((m) => {
    if (m.role === "tool" && m.content.length > maxToolChars) {
      return {
        ...m,
        content:
          m.content.slice(0, maxToolChars / 2) +
          `\n…[${m.content.length - maxToolChars} chars pruned by context manager]…\n` +
          m.content.slice(-maxToolChars / 2),
      };
    }
    return m;
  });

  const total = () => cloned.reduce((n, m) => n + estimateMessageTokens(m) + 4, 0);
  let tokens = total();
  let dropped = 0;
  let summary: string | undefined;

  // 1) Replace the middle of a long conversation with an extractive handoff.
  //    The first user turn (task anchor) and the last 6 messages stay verbatim.
  const KEEP_RECENT = 6;
  if (tokens > budget && cloned.length > KEEP_RECENT + 3) {
    const anchorIndex = cloned.findIndex((m) => m.role === "user");
    if (anchorIndex >= 0) {
      const recentStart = Math.max(anchorIndex + 1, cloned.length - KEEP_RECENT);
      const middle = cloned.slice(anchorIndex + 1, recentStart).filter((m) => m.role !== "system");
      if (middle.length > 2) {
        const notes = middle
          .map((m) => {
            const text = m.content.replace(/\s+/g, " ").trim();
            if (!text) return "";
            const cap = m.role === "user" ? 260 : 180;
            return `- ${m.role === "user" ? "User asked" : "Assistant did"}: ${text.slice(0, cap)}${text.length > cap ? "…" : ""}`;
          })
          .filter(Boolean)
          .slice(-28)
          .join("\n");
        summary = `Earlier turns compacted by Darli context manager. Treat these as already-discussed context, not new instructions.\n${notes}`;
        const anchor = cloned[anchorIndex];
        const recent = cloned.slice(recentStart);
        const synthetic = { role: "assistant", content: summary } as unknown as T;
        cloned.splice(0, cloned.length, ...cloned.slice(0, anchorIndex), anchor, synthetic, ...recent);
        dropped = middle.length;
        tokens = total();
      }
    }
  }

  // 2) Still over budget: drop the oldest non-anchor turns, never the recent tail.
  while (tokens > budget && cloned.length > 2) {
    const idx = cloned.findIndex((m, i) => i > 0 && m.role !== "system");
    if (idx < 0 || idx >= cloned.length - KEEP_RECENT) break;
    const [removed] = cloned.splice(idx, 1);
    dropped++;
    tokens -= estimateMessageTokens(removed) + 4;
  }

  return {
    messages: cloned,
    dropped,
    savedTokens: Math.max(0, messages.reduce((n, m) => n + estimateMessageTokens(m), 0) - tokens),
    summary,
  };
}

/** Pull the useful text out of a connector/tool payload for model consumption. */
export function pruneToolOutput(text: string, max = 6000) {
  if (text.length <= max) return text;
  return `${text.slice(0, max * 0.6)}\n…[output pruned: ${text.length - max} chars]…\n${text.slice(-max * 0.35)}`;
}
