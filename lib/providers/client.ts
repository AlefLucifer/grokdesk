import "server-only";
import type { Attachment, ToolCall } from "@/lib/types";

export class ProviderError extends Error {
  status: number;
  code?: string;
  body?: string;
  constructor(message: string, status = 500, body = "") {
    super(message);
    this.name = "ProviderError";
    this.status = status;
    this.body = body;
  }
}

export interface WireMessage {
  role: "system" | "user" | "assistant" | "tool";
  content: string | Array<Record<string, unknown>> | null;
  tool_calls?: { id: string; type: "function"; function: { name: string; arguments: string } }[];
  tool_call_id?: string;
  name?: string;
}

export interface ToolSchema {
  type: "function";
  function: { name: string; description: string; parameters: Record<string, unknown> };
}

export type StreamChunk =
  | { type: "text"; delta: string }
  | { type: "reasoning"; delta: string }
  | { type: "tool_calls"; calls: ToolCall[] }
  | { type: "usage"; prompt: number; completion: number }
  | { type: "finish"; reason: string };

function assertUrl(baseUrl: string) {
  let u: URL;
  try {
    u = new URL(baseUrl);
  } catch {
    throw new ProviderError("Invalid provider base URL", 400);
  }
  if (!["http:", "https:"].includes(u.protocol)) throw new ProviderError("Provider URL must be http(s)", 400);
  if (u.hostname === "localhost" || u.hostname === "127.0.0.1") return baseUrl;
  if (u.protocol !== "https:") throw new ProviderError("Provider URL must use HTTPS", 400);
  return baseUrl;
}

export function attachmentToParts(attachments: Attachment[] = []) {
  const parts: Array<Record<string, unknown>> = [];
  for (const a of attachments) {
    if (a.text) {
      parts.push({ type: "text", text: `\n\n--- attached file: ${a.name} ---\n${a.text}` });
    } else if (a.dataUrl && a.mime.startsWith("image/")) {
      parts.push({ type: "image_url", image_url: { url: a.dataUrl, detail: "auto" } });
    }
  }
  return parts;
}

function friendly(status: number, body: string) {
  let detail = body.slice(0, 600);
  try {
    const j = JSON.parse(body);
    detail = j.error?.message || j.message || j.error || detail;
  } catch {
    /* keep text */
  }
  const map: Record<number, string> = {
    400: "The provider rejected the request",
    401: "Invalid API key — check it in Settings",
    402: "Out of credits on this provider",
    403: "Key lacks permission / region blocked",
    404: "Endpoint or model not found — sync the model list",
    413: "Request too large — compact the context",
    429: "Rate limit hit on this provider",
    500: "Provider internal error",
    502: "Provider gateway error",
    503: "Model overloaded, try again",
  };
  return `${map[status] ?? `Provider error ${status}`}: ${typeof detail === "string" ? detail : JSON.stringify(detail)}`;
}

export async function fetchModels(baseUrl: string, apiKey: string) {
  const url = `${assertUrl(baseUrl).replace(/\/$/, "")}/models`;
  const res = await fetch(url, {
    headers: {
      ...(apiKey ? { Authorization: `Bearer ${apiKey}` } : {}),
      Accept: "application/json",
    },
    cache: "no-store",
    signal: AbortSignal.timeout(20000),
  });
  const text = await res.text();
  if (!res.ok) throw new ProviderError(friendly(res.status, text), res.status, text);
  try {
    return JSON.parse(text);
  } catch {
    throw new ProviderError("Provider returned non-JSON model list", 502, text);
  }
}

export interface StreamOptions {
  baseUrl: string;
  apiKey: string;
  model: string;
  messages: WireMessage[];
  tools?: ToolSchema[];
  temperature?: number;
  maxTokens?: number;
  signal?: AbortSignal;
  extraHeaders?: Record<string, string>;
  timeoutMs?: number;
  /** Called once the provider responds, for quota headers. */
  onHeaders?: (headers: Headers) => void;
}

/** Streams an OpenAI-compatible chat completion, normalising provider quirks. */
export async function* streamCompletion(opts: StreamOptions): AsyncGenerator<StreamChunk> {
  const url = `${assertUrl(opts.baseUrl).replace(/\/$/, "")}/chat/completions`;
  const body: Record<string, unknown> = {
    model: opts.model,
    messages: opts.messages,
    stream: true,
    stream_options: { include_usage: true },
  };
  if (opts.tools?.length) {
    body.tools = opts.tools;
    body.tool_choice = "auto";
  }
  if (opts.temperature !== undefined) body.temperature = opts.temperature;
  if (opts.maxTokens) body.max_tokens = opts.maxTokens;

  const doFetch = async (payload: Record<string, unknown>, signal: AbortSignal) =>
    fetch(url, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "text/event-stream",
        ...(opts.apiKey ? { Authorization: `Bearer ${opts.apiKey}` } : {}),
        ...(opts.extraHeaders || {}),
      },
      body: JSON.stringify(payload),
      signal,
      cache: "no-store",
    });

  const controller = new AbortController();
  const onAbort = () => controller.abort();
  opts.signal?.addEventListener("abort", onAbort);
  const timer = setTimeout(() => controller.abort(), opts.timeoutMs ?? 180000);

  let res: Response;
  try {
    res = await doFetch(body, controller.signal);
    if (!res.ok && (res.status === 400 || res.status === 422)) {
      const first = await res.clone().text();
      // some providers reject stream_options/tools — retry degraded once
      if (/stream_options|unknown field|unsupported|tool_choice/i.test(first)) {
        const relaxed = { ...body };
        delete relaxed.stream_options;
        if (opts.tools?.length) delete relaxed.tool_choice;
        res = await doFetch(relaxed, controller.signal);
      }
    }
  } catch (err) {
    clearTimeout(timer);
    opts.signal?.removeEventListener("abort", onAbort);
    if ((err as Error).name === "AbortError" && !opts.signal?.aborted) {
      throw new ProviderError("Provider timed out", 504);
    }
    if (opts.signal?.aborted) throw new ProviderError("Stopped", 499);
    throw new ProviderError(`Cannot reach provider: ${(err as Error).message}`, 502);
  }

  opts.onHeaders?.(res.headers);

  if (!res.ok) {
    const text = await res.text().catch(() => "");
    clearTimeout(timer);
    opts.signal?.removeEventListener("abort", onAbort);
    throw new ProviderError(friendly(res.status, text), res.status, text);
  }

  const ctype = res.headers.get("content-type") || "";
  if (!res.body) throw new ProviderError("Provider returned an empty stream", 502);

  // Non-streaming fallback: some gateways ignore stream:true.
  if (!ctype.includes("event-stream") && ctype.includes("json")) {
    const data = (await res.json()) as Record<string, any>;
    clearTimeout(timer);
    opts.signal?.removeEventListener("abort", onAbort);
    const choice = data.choices?.[0];
    const content = choice?.message?.content;
    if (typeof content === "string" && content) yield { type: "text", delta: content };
    const reasoning = choice?.message?.reasoning_content || choice?.message?.reasoning;
    if (typeof reasoning === "string" && reasoning) yield { type: "reasoning", delta: reasoning };
    if (Array.isArray(choice?.message?.tool_calls)) {
      const calls: ToolCall[] = choice.message.tool_calls.map((tc: any) => ({
        id: tc.id || `call_${Math.random().toString(36).slice(2, 9)}`,
        name: tc.function?.name || "unknown",
        args: safeParse(tc.function?.arguments),
      }));
      if (calls.length) yield { type: "tool_calls", calls };
    }
    if (data.usage) {
      yield {
        type: "usage",
        prompt: data.usage.prompt_tokens ?? 0,
        completion: data.usage.completion_tokens ?? 0,
      };
    }
    yield { type: "finish", reason: choice?.finish_reason || "stop" };
    return;
  }

  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  const toolAcc = new Map<number, { id: string; name: string; args: string }>();
  let finishReason = "stop";
  let done = false;
  let sawText = false;

  const handlePayload = (payload: string): StreamChunk[] => {
    const out: StreamChunk[] = [];
    if (!payload || payload === "[DONE]") {
      done = true;
      return out;
    }
    let json: any;
    try {
      json = JSON.parse(payload);
    } catch {
      return out;
    }
    if (json.error) throw new ProviderError(friendly(json.error?.code || 500, JSON.stringify(json.error)), 502);
    const choice = json.choices?.[0];
    const delta = choice?.delta ?? choice?.message ?? {};
    const text = delta?.content;
    if (typeof text === "string" && text) {
      sawText = true;
      out.push({ type: "text", delta: text });
    } else if (Array.isArray(text)) {
      for (const part of text) if (part?.text) out.push({ type: "text", delta: part.text });
    }
    const reasoning = delta?.reasoning_content ?? delta?.reasoning ?? delta?.thinking;
    if (typeof reasoning === "string" && reasoning) out.push({ type: "reasoning", delta: reasoning });
    if (Array.isArray(delta?.tool_calls)) {
      for (const tc of delta.tool_calls) {
        const idx = typeof tc.index === "number" ? tc.index : toolAcc.size;
        const cur = toolAcc.get(idx) ?? { id: tc.id || "", name: "", args: "" };
        if (tc.id) cur.id = tc.id;
        if (tc.function?.name) cur.name += tc.function.name;
        if (tc.function?.arguments) cur.args += tc.function.arguments;
        toolAcc.set(idx, cur);
      }
    }
    if (choice?.finish_reason) finishReason = choice.finish_reason;
    if (json.usage) {
      out.push({
        type: "usage",
        prompt: json.usage.prompt_tokens ?? json.usage.input_tokens ?? 0,
        completion: json.usage.completion_tokens ?? json.usage.output_tokens ?? 0,
      });
    }
    return out;
  };

  try {
    while (!done) {
      const { value, done: streamDone } = await reader.read();
      if (streamDone) break;
      buffer += decoder.decode(value, { stream: true });
      // normalise CRLF, process complete lines
      const lines = buffer.split(/\r?\n/);
      buffer = lines.pop() ?? "";
      for (const line of lines) {
        const trimmed = line.trim();
        if (!trimmed || trimmed.startsWith(":")) continue;
        if (!trimmed.startsWith("data:")) continue;
        const payload = trimmed.slice(5).trim();
        for (const chunk of handlePayload(payload)) yield chunk;
      }
      if (buffer.length > 1_000_000) buffer = "";
    }
    if (buffer.trim().startsWith("data:")) {
      for (const chunk of handlePayload(buffer.trim().slice(5).trim())) yield chunk;
    }
  } finally {
    clearTimeout(timer);
    opts.signal?.removeEventListener("abort", onAbort);
    reader.releaseLock();
  }

  if (toolAcc.size) {
    const calls: ToolCall[] = [...toolAcc.entries()]
      .sort((a, b) => a[0] - b[0])
      .map(([i, t]) => ({
        id: t.id || `call_${i}_${Math.random().toString(36).slice(2, 8)}`,
        name: t.name || "unknown",
        args: safeParse(t.args),
      }));
    yield { type: "tool_calls", calls };
  }
  yield { type: "finish", reason: sawText || toolAcc.size ? finishReason : "empty" };
}

function safeParse(raw: unknown): Record<string, unknown> {
  if (raw && typeof raw === "object") return raw as Record<string, unknown>;
  if (typeof raw !== "string" || !raw.trim()) return {};
  try {
    const parsed = JSON.parse(raw);
    return typeof parsed === "object" && parsed ? parsed : { value: parsed };
  } catch {
    return { _raw: raw };
  }
}

/** Non-streaming completion used by automations, titling and the studio. */
export async function complete(opts: StreamOptions & { maxTokens?: number }): Promise<{
  text: string;
  reasoning: string;
  usage: { prompt: number; completion: number };
}> {
  let text = "";
  let reasoning = "";
  const usage = { prompt: 0, completion: 0 };
  for await (const chunk of streamCompletion({ ...opts, tools: undefined })) {
    if (chunk.type === "text") text += chunk.delta;
    if (chunk.type === "reasoning") reasoning += chunk.delta;
    if (chunk.type === "usage") {
      usage.prompt = chunk.prompt || usage.prompt;
      usage.completion = chunk.completion || usage.completion;
    }
  }
  return { text, reasoning, usage };
}

async function inlineRemote(url: string, maxBytes = 6_000_000): Promise<string> {
  try {
    const res = await fetch(url, { signal: AbortSignal.timeout(60_000), cache: "no-store" });
    if (!res.ok) return url;
    const type = res.headers.get("content-type") || "image/png";
    if (!type.startsWith("image/")) return url;
    const length = Number(res.headers.get("content-length") || 0);
    if (length > maxBytes) return url;
    const buffer = Buffer.from(await res.arrayBuffer());
    if (buffer.byteLength > maxBytes) return url;
    return `data:${type};base64,${buffer.toString("base64")}`;
  } catch {
    return url;
  }
}

export async function generateImage(opts: {
  baseUrl: string;
  apiKey: string;
  model: string;
  prompt: string;
  size?: string;
  timeoutMs?: number;
  onHeaders?: (headers: Headers) => void;
  onUsage?: (tokens: number) => void;
}): Promise<string> {
  const url = `${assertUrl(opts.baseUrl).replace(/\/$/, "")}/images/generations`;
  const attempt = async (withFormat: boolean, size: string) => {
    const res = await fetch(url, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(opts.apiKey ? { Authorization: `Bearer ${opts.apiKey}` } : {}),
      },
      body: JSON.stringify({
        model: opts.model,
        prompt: opts.prompt,
        n: 1,
        size,
        ...(withFormat ? { response_format: "b64_json" } : {}),
      }),
      signal: AbortSignal.timeout(opts.timeoutMs ?? 150000),
    });
    opts.onHeaders?.(res.headers);
    const text = await res.text();
    return { res, text };
  };
  let withFormat = true;
  let size = opts.size || "1024x1024";
  let { res, text } = await attempt(withFormat, size);
  if (res.status === 400) {
    // 400 means the request was rejected before rendering, so a corrected retry
    // is free. Never retry a timeout or 5xx here: those may already be billed.
    let retry = false;
    if (/response_format|unknown|unsupported/i.test(text)) {
      withFormat = false;
      retry = true;
    }
    if (size !== "1024x1024" && /size|dimension|resolution|width|height/i.test(text)) {
      size = "1024x1024";
      retry = true;
    }
    if (retry) ({ res, text } = await attempt(withFormat, size));
  }
  if (!res.ok) throw new ProviderError(friendly(res.status, text), res.status, text);
  const json = JSON.parse(text);
  const u = json.usage || {};
  const totalTokens = Number(
    u.total_tokens ??
      u.total ??
      (Number(u.output_tokens ?? u.completion_tokens ?? 0) + Number(u.input_tokens ?? u.prompt_tokens ?? 0))
  );
  if (Number.isFinite(totalTokens) && totalTokens > 0) opts.onUsage?.(totalTokens);
  const b64 = json.data?.[0]?.b64_json || json.b64_json;
  const remote = json.data?.[0]?.url || json.url;
  if (b64) return `data:${json.data?.[0]?.mime_type || "image/png"};base64,${b64}`;
  if (remote) return inlineRemote(String(remote));
  throw new ProviderError("Provider returned no image data", 502, text.slice(0, 400));
}

export interface VideoResult {
  url?: string;
  dataUrl?: string;
  raw?: string;
  engineNote?: string;
}

function videoFromPayload(json: unknown): VideoResult | null {
  if (!json || typeof json !== "object") return null;
  const obj = json as Record<string, unknown>;
  const data = Array.isArray(obj.data) ? (obj.data[0] as Record<string, unknown> | undefined) : undefined;
  const output = Array.isArray(obj.output) ? (obj.output[0] as unknown) : undefined;
  const b64 = (data?.b64_json as string | undefined) || (obj.b64_json as string | undefined);
  if (b64) return { dataUrl: `data:video/mp4;base64,${b64}` };
  const url =
    (data?.url as string | undefined) ||
    (obj.url as string | undefined) ||
    (obj.video_url as string | undefined) ||
    (typeof output === "string" ? output : (output as { url?: string } | undefined)?.url) ||
    ((obj.video as { url?: string } | undefined)?.url);
  if (url && /^https?:\/\//.test(url)) return { url };
  return null;
}

/**
 * Native video generation over OpenAI-compatible routes. Providers differ:
 * some answer synchronously, some return a job id that must be polled.
 * Supports /videos/generations (JSON) and /videos (multipart, OpenAI style).
 */
export async function generateVideo(opts: {
  baseUrl: string;
  apiKey: string;
  model: string;
  prompt: string;
  size?: string;
  seconds?: number;
}): Promise<VideoResult> {
  const base = assertUrl(opts.baseUrl).replace(/\/$/, "");
  const headers = { ...(opts.apiKey ? { Authorization: `Bearer ${opts.apiKey}` } : {}) };
  const size = opts.size || "1280x720";
  const seconds = opts.seconds || 8;
  const failures: string[] = [];
  let jobId: string | undefined;

  // 1) OpenAI-compatible create call. JSON first, multipart is accepted too.
  try {
    const res = await fetch(`${base}/videos/generations`, {
      method: "POST",
      headers: { ...headers, "Content-Type": "application/json" },
      body: JSON.stringify({ model: opts.model, prompt: opts.prompt, size, seconds, duration: seconds, n: 1 }),
      signal: AbortSignal.timeout(60000),
    });
    const text = await res.text();
    if (res.ok) {
      const json = JSON.parse(text);
      const immediate = videoFromPayload(json);
      if (immediate) return immediate;
      jobId = (json as { id?: string; task_id?: string }).id || (json as { task_id?: string }).task_id;
    } else if (![404, 405, 501].includes(res.status)) {
      failures.push(`videos/generations ${res.status}: ${text.slice(0, 180)}`);
    }
  } catch (err) {
    failures.push(`videos/generations: ${(err as Error).message}`);
  }

  if (!jobId) {
    try {
      const form = new FormData();
      form.set("model", opts.model);
      form.set("prompt", opts.prompt);
      form.set("size", size);
      form.set("seconds", String(seconds));
      const res = await fetch(`${base}/videos`, { method: "POST", headers, body: form, signal: AbortSignal.timeout(60000) });
      const text = await res.text();
      if (res.ok) {
        const json = JSON.parse(text);
        const immediate = videoFromPayload(json);
        if (immediate) return immediate;
        jobId = (json as { id?: string; task_id?: string }).id || (json as { task_id?: string }).task_id;
      } else if (![404, 405, 501].includes(res.status)) {
        failures.push(`videos ${res.status}: ${text.slice(0, 180)}`);
      }
    } catch (err) {
      failures.push(`videos: ${(err as Error).message}`);
    }
  }

  if (jobId) {
    for (let i = 0; i < 36; i++) {
      await new Promise((r) => setTimeout(r, i < 3 ? 2500 : 4000));
      try {
        const res = await fetch(`${base}/videos/${encodeURIComponent(jobId)}`, { headers, signal: AbortSignal.timeout(30000), cache: "no-store" });
        if (!res.ok) continue;
        const json = (await res.json()) as Record<string, unknown>;
        const status = String(json.status || "").toLowerCase();
        if (["failed", "error", "cancelled", "canceled"].includes(status)) {
          failures.push(`job ${jobId} ${status}: ${JSON.stringify(json.error || json).slice(0, 200)}`);
          break;
        }
        const found = videoFromPayload(json);
        if (found) return { ...found, engineNote: `job ${jobId}` };
      } catch {
        /* keep polling */
      }
    }
  }

  throw new ProviderError(
    `Native video endpoint unavailable or timed out for ${opts.model}.${failures.length ? ` ${failures.join(" · ")}` : ""}`,
    502
  );
}
