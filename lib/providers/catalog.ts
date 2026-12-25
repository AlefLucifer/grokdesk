import type { ModelInfo, ProviderInfo } from "@/lib/types";

export interface ProviderSeed {
  id: string;
  name: string;
  baseUrl: string;
  kind: "openai" | "demo";
  note?: string;
  envKey?: string;
  envBase?: string;
}

export const PROVIDER_SEEDS: ProviderSeed[] = [
  {
    id: "freemodel",
    name: "FreeModel",
    baseUrl: "https://freemodel.in/v1",
    kind: "openai",
    envKey: "FREEMODEL_API_KEY",
    envBase: "FREEMODEL_BASE_URL",
    note: "High-quota token pool · OpenAI-compatible",
  },
  {
    id: "anymodel",
    name: "AnyModel",
    baseUrl: "https://anymodel.org/v1",
    kind: "openai",
    envKey: "ANYMODEL_API_KEY",
    envBase: "ANYMODEL_BASE_URL",
    note: "GPT, Claude, Gemini, media + failover on one key",
  },
  {
    id: "demo",
    name: "Demo Engine",
    baseUrl: "demo://local",
    kind: "demo",
    note: "Zero-key offline engine — full UI tour",
  },
];

export const FALLBACK_MODELS: ModelInfo[] = [
  { id: "gpt-6.3", label: "GPT-6.3", context: 1000000, vision: true, tools: true, reasoning: true },
  { id: "claude-opus-5", label: "Claude Opus 5", context: 1000000, vision: true, tools: true, reasoning: true },
  { id: "claude-sonnet-5", label: "Claude Sonnet 5", context: 1000000, vision: true, tools: true, reasoning: true },
  { id: "gemini-3-pro", label: "Gemini 3 Pro", context: 1000000, vision: true, tools: true, reasoning: true },
  { id: "deepseek-v4", label: "DeepSeek V4", context: 1000000, tools: true, reasoning: true },
  { id: "glm-5", label: "GLM-5", context: 1000000, tools: true, reasoning: true },
  { id: "grok-4", label: "Grok 4", context: 256000, vision: true, tools: true, reasoning: true },
  { id: "kimi-k3", label: "Kimi K3", context: 256000, tools: true, reasoning: true },
  { id: "qwen4-max", label: "Qwen4 Max", context: 1000000, tools: true, reasoning: true },
];

const IMAGE_RE = /(^|[/_-])(flux|sdxl|stable-diffusion|seedream|recraft|ideogram|imagen|dall-e|dalle|gpt-image|midjourney|image|images|kolors|hidream|qwen-image|z-image|nano-banana|photon|imagine-image)([/_.-]|$)/i;
const VIDEO_RE = /(^|[/_-])(veo|sora|kling|runway|luma|pika|hailuo|minimax|seedance|wan|ltx|vidu|hunyuan-video|grok-imagine-video|imagine-video|video)([/_.-]|$)/i;

const HEURISTICS: [RegExp, Partial<ModelInfo>][] = [
  [/gpt-5|o3|o4|claude.*(opus|sonnet)|gemini.*pro|grok-4|deepseek-r|thinking|reason/i, { reasoning: true }],
  [/vision|gpt-4o|gpt-5|claude|gemini|grok|llama-4|qwen.*vl|terra/i, { vision: true }],
  [/coder|codestral|qwen|deepseek|llama|mistral|gpt|claude|gemini|glm|kimi/i, { tools: true }],
];

export function modelKind(id: string, raw?: unknown): ModelInfo["kind"] {
  const k = typeof raw === "string" ? raw.toLowerCase() : "";
  // Explicit media kinds win over a generic "text"/"llm" label, because many
  // gateways mark every entry as text even when the model is an image model.
  // Vision models are the exception: `imageToText` is a chat model, not a
  // generator, and must not show up in the Studio media picker.
  if (/image.?to.?text|image2text|img2text|vision|multimodal|ocr/.test(k)) return "chat";
  if (/video|sora|veo|kling|runway|luma|pika|hailuo|minimax/.test(k)) return "video";
  if (/image|img|diffusion|media|flux|sdxl|dall-?e|imagen|ideogram|recraft|seedream/.test(k)) return "image";
  if (/audio|tts|speech|voice|whisper/.test(k)) return "audio";
  if (VIDEO_RE.test(id)) return "video";
  if (IMAGE_RE.test(id)) return "image";
  if (/audio|tts|speech|voice/.test(id)) return "audio";
  return "chat";
}

export function enrichModel(id: string, rawKind?: unknown): ModelInfo {
  const lower = id.toLowerCase();
  const kind = modelKind(id, rawKind);
  const base: ModelInfo = {
    id,
    label: prettyModelName(id),
    context: guessContext(lower),
    tools: kind === "chat",
    vision: kind === "chat" && /vision|gpt-4o|gpt-5|claude|gemini|grok|llama-4|terra/i.test(lower),
    kind,
  };
  if (kind !== "chat") return { ...base, reasoning: false, tools: false };
  if (/embed|whisper|tts|rerank|moderation/i.test(lower)) {
    return { ...base, tools: false, vision: false };
  }
  for (const [re, patch] of HEURISTICS) if (re.test(lower)) Object.assign(base, patch);
  return base;
}

function guessContext(lower: string) {
  if (/gemini|llama-4|gpt-4\.1/.test(lower)) return 1000000;
  if (/gpt-5|o4|qwen|kimi/.test(lower)) return 400000;
  if (/claude|grok/.test(lower)) return 200000;
  if (/deepseek/.test(lower)) return 131072;
  return 128000;
}

export function prettyModelName(id: string) {
  const tail = id.includes("/") ? id.split("/").pop()! : id;
  return tail
    .replace(/[-_]/g, " ")
    .replace(/\b(gpt|llm|v\d)\b/gi, (m) => m.toUpperCase())
    .replace(/\b\w/g, (c) => c.toUpperCase())
    .replace(/\s+/g, " ")
    .trim();
}

export function normalizeModels(raw: unknown): ModelInfo[] {
  if (!raw || typeof raw !== "object") return [];
  const root = raw as Record<string, unknown>;
  const list = Array.isArray(root.data)
    ? root.data
    : Array.isArray(root.models)
      ? root.models
      : Array.isArray(root)
        ? (root as unknown[])
        : [];
  const seen = new Set<string>();
  const out: ModelInfo[] = [];
  for (const entry of list) {
    const id =
      typeof entry === "string"
        ? entry
        : (entry as { id?: string; name?: string; model?: string })?.id ||
          (entry as { name?: string })?.name ||
          (entry as { model?: string })?.model;
    if (!id || typeof id !== "string" || seen.has(id)) continue;
    if (/embed|whisper|rerank|moderation|tts-1|dall-e-2/i.test(id)) continue;
    seen.add(id);
    const e = entry as Record<string, unknown>;
    const ctx =
      Number(e?.context_length) || Number(e?.context_window) || Number(e?.max_context_length) || Number(e?.context) || undefined;
    const rawKind = e?.kind ?? e?.type ?? e?.modality ?? (e?.capabilities as { kind?: unknown } | undefined)?.kind;
    const base = enrichModel(id, rawKind);
    const kind = modelKind(id, rawKind);
    out.push({ ...base, kind, tools: kind === "chat" ? base.tools : false, context: ctx || base.context });
  }
  return out.sort((a, b) => a.id.localeCompare(b.id));
}

export function publicProvider(
  seed: ProviderSeed,
  opts: {
    apiKey?: string;
    models?: ModelInfo[];
    enabled?: boolean;
    baseUrl?: string;
    lastError?: string;
    synced?: number;
    keys?: ProviderInfo["keys"];
    activeKeyId?: string;
  }
): ProviderInfo {
  const hasKey = seed.kind === "demo" ? true : Boolean(opts.apiKey || opts.keys?.some((k) => k.enabled));
  const models = opts.models?.length ? opts.models : seed.kind === "demo" ? FALLBACK_MODELS.slice(0, 6) : [];
  return {
    id: seed.id,
    name: seed.name,
    baseUrl: opts.baseUrl || seed.baseUrl,
    kind: seed.kind,
    enabled: opts.enabled ?? true,
    hasKey,
    envKey: Boolean(seed.envKey && process.env[seed.envKey]),
    note: seed.note,
    models: hasKey ? models : [],
    modelsSyncedAt: opts.synced,
    lastError: opts.lastError ?? null,
    keys: opts.keys,
    activeKeyId: opts.activeKeyId,
  };
}
