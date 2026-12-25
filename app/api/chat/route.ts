import { NextRequest } from "next/server";
import type { ChatRequest, StreamEvent, ToolCall, Usage } from "@/lib/types";
import { json, authorized, unauthorized } from "@/lib/server/session";
import { sessionId } from "@/lib/server/session";
import {
  getConnectors,
  getDailyUsage,
  getMemories,
  getSkills,
  getWorkspace,
  listProviders,
  logUsage,
  recordProviderQuota,
  resolveProvider,
  rotateProviderKey,
} from "@/lib/server/state";
import {
  ProviderError,
  streamCompletion,
  type ToolSchema,
  type WireMessage,
} from "@/lib/providers/client";
import { generateImageReliable } from "@/lib/providers/media";
import { captureMemories } from "@/lib/memory";
import { modelKind } from "@/lib/providers/catalog";
import { persistStudioResult } from "@/lib/studio/jobs";
import { demoCompletion } from "@/lib/providers/demo";
import { buildAgentTools, runTool } from "@/lib/tools";
import { compactMessages, contextWindow, estimateTokens } from "@/lib/tokens";
import { basePrompt } from "@/lib/prompt";
import { isPersian, truncate } from "@/lib/utils";
import { usesTools } from "@/lib/modes";
import type { ChatMessage } from "@/lib/types";

export const runtime = "nodejs";
export const maxDuration = 300;
export const dynamic = "force-dynamic";

const CONCURRENCY = new Map<string, { count: number; reset: number }>();
function rateLimited(sid: string) {
  const now = Date.now();
  const rec = CONCURRENCY.get(sid);
  if (!rec || now > rec.reset) {
    CONCURRENCY.set(sid, { count: 1, reset: now + 60_000 });
    return false;
  }
  rec.count++;
  return rec.count > 40;
}

function wireFromHistory(messages: ChatRequest["messages"]): WireMessage[] {
  // Attachments are re-sent (and re-billed) on every model call, and image
  // base64 is especially expensive. Images are kept only on the newest turn;
  // text attachments survive three turns and are clamped.
  const userIndexes = messages.map((m, i) => (m.role === "user" ? i : -1)).filter((i) => i >= 0);
  const keepAttachments = new Set(userIndexes.slice(-3));
  const newestUser = userIndexes[userIndexes.length - 1] ?? -1;
  return messages.map((m, index) => {
    if (m.role === "user" && m.attachments?.length) {
      const keep = keepAttachments.has(index);
      const parts: Array<Record<string, unknown>> = [];
      if (m.content?.trim()) parts.push({ type: "text", text: m.content });
      for (const a of m.attachments) {
        if (!keep) {
          parts.push({ type: "text", text: `[earlier attachment "${a.name}" omitted from history to save tokens]` });
        } else if (a.text) {
          parts.push({ type: "text", text: `--- ${a.name} ---\n${a.text.slice(0, 12_000)}` });
        } else if (a.dataUrl && a.mime.startsWith("image/")) {
          if (index === newestUser) {
            parts.push({ type: "image_url", image_url: { url: a.dataUrl, detail: "auto" } });
          } else {
            parts.push({ type: "text", text: `[earlier image "${a.name}" omitted from history to save tokens]` });
          }
        }
      }
      return { role: "user", content: parts.length ? parts : [{ type: "text", text: m.content || "" }] };
    }
    return { role: m.role === "tool" ? "assistant" : m.role, content: m.content || "" } as WireMessage;
  });
}

const ACTION_RE_EN =
  /\b(file|files|workspace|create|write|save|read|open|run|execute|build|code|fix|edit|delete|download|search|fetch|scrape|browse|github|repo|commit|pull request|notion|linear|figma|supabase|vercel|connector|image|video|render|generate|deploy|zip|scaffold|task|automation|install|sync)\b/i;
// Persian needs word edges too: "کد" inside "کدوم" (which) must not turn tools on.
const ACTION_RE_FA =
  /(^|[\s،.!؟:])(فایل|ورک‌اسپیس|بساز|درست کن|ذخیره|بخوان|اجرا|کد|ویرایش|حذف|دانلود|جستجو|جست‌وجو|گیت|ریپو|تصویر|عکس|ویدیو|تولید|اتصال|کانکتور|دیپلوی|نصب|همگام)(?=[\s،.!؟:]|$)/i;

/** A greeting or a plain question should not pay for tool schemas or a tool loop. */
function shouldUseTools(opts: {
  mode: string;
  agentMode: boolean;
  query: string;
  policy?: "auto" | "always" | "off";
}) {
  if (opts.policy === "off") return false;
  if (opts.policy === "always") return true;
  if (opts.mode === "chat") return false;
  // Search / Deep Find / Think / Code always keep their tools; only the general
  // Agent mode uses the cheap heuristic.
  if (opts.mode !== "agent") return true;
  const text = opts.query.trim();
  if (!text) return false;
  if (ACTION_RE_EN.test(text) || ACTION_RE_FA.test(text)) return true;
  return text.split(/\s+/).length > 60 && opts.agentMode;
}

/** Only attach connector schemas the request actually mentions. */
function relevantConnectors<T extends { type: string; name: string }>(connectors: T[], query: string): T[] {
  if (!connectors.length) return [];
  const q = query.toLowerCase();
  return connectors.filter((c) => {
    const type = c.type.toLowerCase().replace(/[^a-z0-9]/g, "");
    const name = c.name.toLowerCase();
    if (name.length >= 3 && q.includes(name)) return true;
    if (type.length >= 3 && q.includes(type)) return true;
    if (c.type === "github" && /\b(repo|git|commit|branch|pull request|issue)\b|ریپو|گیت|کامیت|شاخه/.test(q)) return true;
    if (c.type === "vercel" && /\b(deploy|deployment|domain|project)\b|دیپلوی|دامنه/.test(q)) return true;
    if (c.type === "supabase" && /\b(database|sql|table|row|schema)\b|دیتابیس|جدول|پایگاه/.test(q)) return true;
    if (c.type === "notion" && /\b(page|database|workspace|notion)\b|نوشن/.test(q)) return true;
    if (c.type === "linear" && /\b(issue|project|cycle|linear)\b|لینیر|تسک/.test(q)) return true;
    if (c.type === "figma" && /\b(design|frame|file|figma)\b|فیگما|طرح/.test(q)) return true;
    return false;
  });
}

type ProviderList = Awaited<ReturnType<typeof listProviders>>;

function pickFallback(
  list: ProviderList,
  tried: Set<string>,
  requested: string
): { provider: ProviderList[number]; model: string } | null {
  const candidates = list.filter((p) => p.enabled && p.kind !== "demo" && p.hasKey && !tried.has(p.id));
  if (!candidates.length) return null;
  const match = candidates.find((p) => (p.models || []).some((m) => m.id === requested)) || candidates[0];
  const ids = (match.models || []).map((m) => m.id);
  const model = ids.includes(requested) ? requested : ids[0];
  if (!model) return null;
  return { provider: match, model };
}

type ResolvedProvider = Awaited<ReturnType<typeof resolveProvider>>;

function imageAspect(prompt: string): "square" | "landscape" | "portrait" {
  if (/portrait|9:16|vertical|tall|عمودی|پُرتره|پرتره/i.test(prompt)) return "portrait";
  if (/landscape|16:9|wide|cinematic|افقی|سینمایی/i.test(prompt)) return "landscape";
  return "square";
}

/**
 * When the chat model itself is an image model, a text completion is the wrong
 * call. Stream a tool card, render the image, persist it in the workspace, and
 * return a normal assistant message with an inline preview.
 */
function imageReplyStream(opts: {
  sid: string;
  provider: ResolvedProvider;
  model: string;
  prompt: string;
  persian: boolean;
  dailyTokenBudget: number;
}): Response {
  const encoder = new TextEncoder();
  const stream = new ReadableStream<Uint8Array>({
    async start(controller) {
      let closed = false;
      const send = (event: StreamEvent) => {
        if (closed) return;
        try {
          controller.enqueue(encoder.encode(`${JSON.stringify(event)}\n`));
        } catch {
          closed = true;
        }
      };
      const finish = () => {
        if (closed) return;
        closed = true;
        try {
          controller.close();
        } catch {
          /* already closed */
        }
      };

      const call: ToolCall = {
        id: `img_${crypto.randomUUID().replace(/-/g, "").slice(0, 10)}`,
        name: "generate_image",
        args: { prompt: opts.prompt, model: opts.model, provider: opts.provider.name },
      };
      const started = Date.now();
      send({ type: "start", model: opts.model, providerId: opts.provider.id, step: 1 });
      send({ type: "status", message: opts.persian ? "در حال ساخت تصویر…" : "Rendering the image…", level: "info" });
      send({ type: "tool_start", call, step: 1 });

      const aspect = imageAspect(opts.prompt);
      // Keep every render near one megapixel. Image APIs bill by output pixels
      // (some gateways report ~200k "tokens" for a large render), so 1.5MP
      // defaults were quietly 50% more expensive for no visible gain.
      const size = aspect === "landscape" ? "1280x720" : aspect === "portrait" ? "720x1280" : "1024x1024";
      let saved;
      let attempts = 0;
      let billedTokens = 0;
      try {
        const generated = await generateImageReliable(opts.sid, {
          providerId: opts.provider.id,
          model: opts.model,
          prompt: opts.prompt,
          size,
          timeoutMs: 75_000,
          totalTimeoutMs: 150_000,
          dailyTokenBudget: opts.dailyTokenBudget,
        });
        attempts = generated.attempts;
        billedTokens = generated.tokens || 0;
        const result = {
          code: generated.dataUrl.startsWith("data:image/") ? generated.dataUrl : "",
          url: generated.remoteUrl,
          engine: `${generated.providerName} · ${generated.model}`,
          prompt: opts.prompt,
          native: true,
          mediaKind: "image" as const,
          note: generated.attempts > 1
            ? opts.persian
              ? `در تلاش ${generated.attempts} با کلید ${generated.keyLabel} ساخته شد.`
              : `Succeeded on attempt ${generated.attempts} with ${generated.keyLabel}.`
            : undefined,
        };
        saved = await persistStudioResult({ sid: opts.sid, kind: "image", prompt: opts.prompt }, result);
      } catch (err) {
        const message = (err as Error).message || "Image generation failed";
        attempts = (err as { attempts?: number }).attempts || 0;
        send({
          type: "tool_result",
          call,
          step: 1,
          result: {
            id: call.id,
            name: call.name,
            ok: false,
            content: message.slice(0, 1600),
            elapsedMs: Date.now() - started,
          },
        });
        const text = opts.persian
          ? `ساخت تصویر ناموفق بود و هیچ فایلی ذخیره نشد. اگر خطا timeout یا 5xx بوده، provider ممکن است همان رندر را حساب کرده باشد؛ عمداً دوباره ارسال نشد.\n\n${message}`
          : `Image generation failed and nothing was saved. If the error was a timeout or 5xx, the provider may still bill that render — Darli did not resend it.\n\n${message}`;
        send({ type: "text", delta: text });
        send({ type: "status", message, level: "warn" });
        const usage: Usage = { promptTokens: 0, completionTokens: 0, totalTokens: 0 };
        send({ type: "usage", usage });
        send({ type: "done", finish: "error", steps: 1, usage });
        finish();
        return;
      }

      const elapsed = Date.now() - started;
      const ok = Boolean(saved.filePath || saved.code || saved.url);
      const location = saved.filePath ? `\`${saved.filePath}\`` : "";
      send({
        type: "tool_result",
        call,
        step: 1,
        result: {
          id: call.id,
          name: call.name,
          ok,
          content: ok
            ? `Image · ${saved.engine}${location ? ` · ${location}` : ""}${attempts > 1 ? ` · attempt ${attempts}` : ""}`
            : saved.note || "Image generation failed",
          elapsedMs: elapsed,
        },
      });
      if (saved.filePath && saved.mediaKind === "image") {
        send({ type: "file", path: saved.filePath, kind: saved.filePath.endsWith(".url.txt") ? "text" : "image" });
      }
      const remoteImage = saved.mediaKind === "image" && saved.url && !saved.filePath?.match(/\.(png|jpe?g|webp|gif|svg)$/i) ? saved.url : "";
      const baseText = ok
        ? opts.persian
          ? saved.filePath
            ? `تصویر ساخته شد و در ورک‌اسپیس ذخیره شد: ${location}`
            : `تصویر ساخته شد · ${saved.engine}`
          : saved.filePath
            ? `Image generated and saved to ${location}.`
            : `Image generated with ${saved.engine}.`
        : opts.persian
          ? `ساخت تصویر ناموفق بود: ${saved.note || "خطای نامشخص"}`
          : `Image generation failed: ${saved.note || "unknown error"}`;
      const billed =
        billedTokens > 0
          ? opts.persian
            ? `\n\nمصرف گزارش‌شدهٔ provider: حدود ${billedTokens.toLocaleString("en-US")} توکن برای همین رندر.`
            : `\n\nProvider-reported usage: ~${billedTokens.toLocaleString("en-US")} tokens for this render.`
          : "";
      const text = `${remoteImage ? `${baseText}\n\n![generated image](${remoteImage})` : baseText}${billed}`;
      send({ type: "text", delta: text });
      if (saved.note) send({ type: "status", message: saved.note, level: "info" });
      const usage: Usage = {
        promptTokens: 0,
        completionTokens: billedTokens,
        totalTokens: billedTokens,
      };
      send({ type: "usage", usage });
      send({ type: "done", finish: "stop", steps: 1, usage });
      finish();
    },
    cancel() {
      /* client aborted — the render still finishes and is persisted */
    },
  });
  return new Response(stream, {
    headers: {
      "Content-Type": "application/x-ndjson; charset=utf-8",
      "Cache-Control": "no-cache, no-transform",
      "X-Accel-Buffering": "no",
      Connection: "keep-alive",
    },
  });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  if (rateLimited(sid)) return json({ error: "Too many requests — wait a minute." }, { status: 429 });

  let body: ChatRequest;
  try {
    body = (await req.json()) as ChatRequest;
  } catch {
    return json({ error: "Invalid JSON body" }, { status: 400 });
  }
  if (!Array.isArray(body.messages) || !body.messages.length) {
    return json({ error: "messages[] is required" }, { status: 400 });
  }

  const provider = await resolveProvider(sid, body.providerId || "freemodel");
  const isDemo = provider.kind === "demo";
  if (!isDemo && !provider.apiKey) {
    return json(
      {
        error: provider.keysExhausted
          ? `Every API key for ${provider.name} is at its token cap or cooling down after a provider error. Add another key in Settings → Providers — failover will resume automatically.`
          : `No API key for ${provider.name}. Add it in Settings → Providers, or switch to Demo Engine.`,
        code: provider.keysExhausted ? "keys_exhausted" : "missing_key",
      },
      { status: 400 }
    );
  }

  const model = body.model || (isDemo ? "demo-engine" : "gpt-5");
  const catalog = await listProviders(sid);
  const catalogModel = catalog.find((p) => p.id === provider.id)?.models.find((m) => m.id === model);
  const selectedKind = catalogModel?.kind ?? modelKind(model);
  const lastUserPrompt = [...body.messages].reverse().find((m) => m.role === "user")?.content?.trim() || "";

  // Safety net against a runaway session: the provider dashboard is the source
  // of truth, but this stops our own ledger from silently crossing a ceiling.
  const dailyCap = Math.max(0, Math.round(body.dailyTokenBudget ?? 1_000_000));
  const spentToday = (await getDailyUsage(sid).catch(() => ({ tokens: 0 }))).tokens;
  if (dailyCap > 0 && spentToday >= dailyCap) {
    return json(
      {
        error: `Daily token cap reached (${spentToday.toLocaleString("en-US")} / ${dailyCap.toLocaleString("en-US")}). Raise it in Settings → Model behaviour or wait until tomorrow.`,
        code: "daily_budget",
      },
      { status: 429 }
    );
  }

  if (!isDemo && selectedKind === "image" && lastUserPrompt) {
    return imageReplyStream({
      sid,
      provider,
      model,
      prompt: lastUserPrompt,
      persian: isPersian(lastUserPrompt),
      dailyTokenBudget: dailyCap,
    });
  }
  const agentMode = Boolean(body.agentMode);
  const mode = body.mode ?? (agentMode ? "agent" : "chat");
  const toolsRequested = agentMode || usesTools(mode);
  const toolsOn = toolsRequested && shouldUseTools({ mode, agentMode, query: lastUserPrompt, policy: body.toolPolicy });
  const toolsSkipped = toolsRequested && !toolsOn;
  const lastUser = [...body.messages].reverse().find((m) => m.role === "user");
  const persian = isPersian(lastUser?.content || "");
  const captured = await captureMemories(sid, lastUser?.content || "").catch(() => []);

  const [files, skills, memories, connectors, providers] = await Promise.all([
    toolsOn ? getWorkspace(sid).then((ws) => Object.values(ws)) : Promise.resolve([]),
    getSkills(sid),
    getMemories(sid),
    getConnectors(sid).then((all) => all.filter((c) => c.status === "connected")),
    Promise.resolve(catalog),
  ]);
  // Connector schemas are only paid for when the message names the service.
  const toolConnectors = toolsOn ? relevantConnectors(connectors, lastUserPrompt) : [];

  const system = basePrompt({
    model,
    providerName: provider.name,
    agent: toolsOn,
    mode,
    demo: isDemo,
    persian,
    // File inventory and connector list are only useful when tools can act on them.
    files: toolsOn ? files : [],
    skills,
    memories: memories.slice(0, toolsOn ? 12 : 6),
    connectors: toolsOn ? connectors : [],
    extra: body.system,
    query: lastUserPrompt,
    skillIds: body.skillIds,
  });

  let schemas: ToolSchema[] = [];
  if (toolsOn) {
    const built = await buildAgentTools({
      sid,
      provider: { baseUrl: provider.baseUrl, apiKey: provider.apiKey, kind: provider.kind, id: provider.id },
      // Generic connectors are cheap one-schema tools; MCP servers can expose
      // many. Fill the schema budget with the former first.
      connectors: [...toolConnectors].sort((a, b) => Number(a.type === "mcp") - Number(b.type === "mcp")),
      model,
    });
    schemas = built.schemas;
  }

  const win = contextWindow(model);
  const reserve = Math.min(8000, Math.max(2000, body.maxTokens || 4000));
  // 200k was effectively "never compact" and made every agent step re-bill a
  // giant history. Defaults scale with the work: plain chat keeps 8k, agent
  // 12k, code 24k. Users can raise these in Settings.
  const defaultContext = mode === "chat" ? 8_000 : mode === "code" ? 24_000 : 12_000;
  const defaultTurn = mode === "chat" ? 12_000 : mode === "code" ? 60_000 : 40_000;
  const contextBudget = Math.min(win, Math.max(8_000, Math.round(body.contextBudget || defaultContext)));
  const turnTokenBudget = Math.min(400_000, Math.max(8_000, Math.round(body.turnTokenBudget || defaultTurn)));
  const compacted =
    body.compact === false
      ? { messages: body.messages, dropped: 0, savedTokens: 0, summary: undefined }
      : compactMessages(
          body.messages.map((m) => ({ role: m.role, content: m.content, attachments: m.attachments })),
          { budget: contextBudget, reserve }
        );
  const droppedNotice = compacted.dropped > 0;

  const wire: WireMessage[] = [
    { role: "system", content: system },
    ...wireFromHistory(compacted.messages as ChatRequest["messages"]),
  ];

  const encoder = new TextEncoder();
  const stream = new ReadableStream<Uint8Array>({
    async start(controller) {
      let closed = false;
      const send = (event: StreamEvent) => {
        if (closed) return;
        try {
          controller.enqueue(encoder.encode(`${JSON.stringify(event)}\n`));
        } catch {
          closed = true;
        }
      };
      const finish = () => {
        if (!closed) {
          closed = true;
          try {
            controller.close();
          } catch {
            /* already closed */
          }
        }
      };

      const usage: Usage = { promptTokens: 0, completionTokens: 0, totalTokens: 0, savedTokens: compacted.savedTokens };
      let steps = 0;
      let totalText = "";
      const startedAt = Date.now();

      let activeProvider = provider;
      let activeModel = model;
      const tried = new Set<string>([provider.id]);
      let sentAny = false;
      let keyRotations = 0;

      try {
        send({ type: "start", model, providerId: provider.id, mode });
        if (toolsSkipped) {
          send({
            type: "status",
            message: persian
              ? "این پیام به ابزار نیاز ندارد؛ برای صرفه‌جویی در توکن بدون ابزار پاسخ داده می‌شود."
              : "No tools needed for this message — answering without tool schemas to save tokens.",
            level: "info",
          });
        }
        if (dailyCap > 0 && spentToday >= dailyCap * 0.8) {
          send({
            type: "status",
            message: `Daily usage ${spentToday.toLocaleString("en-US")} / ${dailyCap.toLocaleString("en-US")} tokens — nearing the cap set in Settings.`,
            level: "warn",
          });
        }
        if (captured.length) {
          send({
            type: "status",
            message:
              captured.length === 1
                ? `Saved to long-term memory: ${captured[0].text.slice(0, 90)}`
                : `Saved ${captured.length} long-term memories`,
            level: "info",
          });
        }
        if (droppedNotice) {
          send({
            type: "status",
            message: `Context compacted · ${compacted.dropped} old turns dropped · ~${compacted.savedTokens} tokens saved`,
            level: "info",
          });
        }

        const MAX_STEPS = toolsOn ? 4 : 1;
        let finishReason = "stop";

        while (steps < MAX_STEPS) {
          if (req.signal.aborted) throw new ProviderError("Stopped", 499);
          if (steps > 0 && usage.totalTokens >= turnTokenBudget) {
            finishReason = "token_budget";
            send({
              type: "status",
              message: `Token budget reached (${usage.totalTokens.toLocaleString("en-US")} / ${turnTokenBudget.toLocaleString("en-US")}) — stopping this reply. Raise the cap in Settings if you need more steps.`,
              level: "warn",
            });
            break;
          }
          steps++;
          let assistantText = "";
          let reasoningText = "";
          let toolCalls: ToolCall[] = [];
          let finish = "stop";

          const iterable: AsyncGenerator<
            | { type: "text"; delta: string }
            | { type: "reasoning"; delta: string }
            | { type: "tool_calls"; calls: ToolCall[] }
            | { type: "usage"; prompt: number; completion: number }
            | { type: "finish"; reason: string }
          > = isDemo
            ? demoCompletion({ messages: wire, tools: schemas, agentMode: toolsOn, mode })
            : streamCompletion({
                baseUrl: activeProvider.baseUrl,
                apiKey: activeProvider.apiKey,
                model: activeModel,
                messages: wire,
                tools: schemas.length ? schemas : undefined,
                temperature: body.temperature,
                maxTokens: body.maxTokens,
                signal: req.signal,
                onHeaders: (headers) => {
                  if (activeProvider.keyId) {
                    void recordProviderQuota(sid, activeProvider.id, activeProvider.keyId, headers).catch(() => {});
                  }
                },
              });

          try {
            for await (const chunk of iterable) {
              if (chunk.type === "text") {
                assistantText += chunk.delta;
                sentAny = true;
                send({ type: "text", delta: chunk.delta });
              } else if (chunk.type === "reasoning") {
                reasoningText += chunk.delta;
                send({ type: "reasoning", delta: chunk.delta });
              } else if (chunk.type === "usage") {
                usage.promptTokens += chunk.prompt;
                usage.completionTokens += chunk.completion;
              } else if (chunk.type === "tool_calls") {
                toolCalls = chunk.calls;
                sentAny = true;
              } else if (chunk.type === "finish") {
                finish = chunk.reason;
              }
            }
          } catch (streamErr) {
            const pe = streamErr as ProviderError;
            const quotaMessage = /quota|credit|insufficient|billing|balance|exceeded|token limit/i.test(pe.message || "");
            const keyFailure =
              pe instanceof ProviderError &&
              ([401, 402, 403, 429].includes(pe.status) || quotaMessage) &&
              Boolean(activeProvider.keyId) &&
              !req.signal.aborted &&
              keyRotations < 4;
            if (keyFailure) {
              const failedKey = activeProvider.keyId;
              const rotated = await rotateProviderKey(
                sid,
                activeProvider.id,
                failedKey,
                pe.message || `HTTP ${pe.status}`
              ).catch(() => null);
              if (rotated?.apiKey && rotated.apiKey !== activeProvider.apiKey) {
                send({
                  type: "status",
                  message: sentAny
                    ? `${activeProvider.name} key ${failedKey} hit its limit — switched to ${rotated.keyLabel || rotated.keyId} for the next turn`
                    : `${activeProvider.name} key ${failedKey} hit its limit — retrying with ${rotated.keyLabel || rotated.keyId}`,
                  level: "warn",
                });
                activeProvider = rotated;
                keyRotations++;
                if (!sentAny) {
                  steps--;
                  continue;
                }
              }
            }
            const retryable =
              pe instanceof ProviderError &&
              ([401, 402, 403, 429, 500, 502, 503, 504].includes(pe.status) || quotaMessage) &&
              !req.signal.aborted;
            const fallback = retryable && !sentAny && keyRotations < 4 ? pickFallback(providers, tried, model) : null;
            if (!fallback) throw streamErr;
            const resolved = await resolveProvider(sid, fallback.provider.id).catch(() => null);
            if (!resolved?.apiKey) throw streamErr;
            send({
              type: "status",
              message: `${activeProvider.name} is unavailable — retrying on ${fallback.provider.name}`,
              level: "warn",
            });
            activeProvider = resolved;
            activeModel = fallback.model;
            tried.add(fallback.provider.id);
            steps--;
            continue;
          }

          usage.totalTokens = usage.promptTokens + usage.completionTokens;

          if (!toolCalls.length || !toolsOn) {
            finishReason = finish || "stop";
            totalText = assistantText;
            break;
          }

          // assistant turn that requests tools
          wire.push({
            role: "assistant",
            content: assistantText || null,
            tool_calls: toolCalls.map((c) => ({
              id: c.id,
              type: "function" as const,
              function: { name: c.name, arguments: JSON.stringify(c.args ?? {}) },
            })),
          });

          for (const call of toolCalls) {
            if (req.signal.aborted) break;
            send({ type: "tool_start", call, step: steps });
            const t0 = Date.now();
            let outcome;
            try {
              outcome = await runTool(call.name, call.args || {}, {
                sid,
                provider: { ...provider, id: provider.id },
                connectors: toolConnectors,
                model,
              });
            } catch (err) {
              outcome = { content: `Tool crashed: ${(err as Error).message}` };
            }
            const elapsed = Date.now() - t0;
            send({
              type: "tool_result",
              call,
              step: steps,
              result: {
                id: call.id,
                name: call.name,
                ok: !outcome.content.startsWith("✗") && !outcome.content.startsWith("Unknown tool"),
                content: truncate(outcome.content, 5000),
                elapsedMs: elapsed,
              },
            });
            for (const f of outcome.files || []) send({ type: "file", path: f.path, kind: f.kind });
            const plan = outcome.meta?.plan;
            if (Array.isArray(plan)) {
              send({
                type: "plan",
                steps: plan.map((p) => ({
                  title: String((p as { title?: string }).title ?? ""),
                  status: String((p as { status?: string }).status ?? "pending"),
                })),
              });
            }
            wire.push({
              role: "tool",
              tool_call_id: call.id,
              name: call.name,
              content: truncate(outcome.content, 5000),
            });
          }

          if (steps >= MAX_STEPS) {
            finishReason = "step_limit";
            send({ type: "status", message: "Step limit reached — wrapping up.", level: "warn" });
            break;
          }
        }

        usage.totalTokens = usage.promptTokens + usage.completionTokens;
        if (!usage.totalTokens) {
          usage.promptTokens = wire.reduce(
            (n, m) => n + estimateTokens(typeof m.content === "string" ? m.content : JSON.stringify(m.content)),
            0
          );
          usage.completionTokens = estimateTokens(totalText);
          usage.totalTokens = usage.promptTokens + usage.completionTokens;
        }
        send({ type: "usage", usage });
        send({ type: "done", finish: finishReason, steps, usage });

        await logUsage(sid, {
          at: Date.now(),
          providerId: activeProvider.id,
          model: activeModel,
          promptTokens: usage.promptTokens,
          completionTokens: usage.completionTokens,
          savedTokens: usage.savedTokens || 0,
          keyId: activeProvider.keyId,
          keyLabel: activeProvider.keyLabel,
          kind: "chat",
        }).catch(() => {});
      } catch (err) {
        const e = err as ProviderError;
        if (e.message === "Stopped" || req.signal.aborted) {
          send({ type: "done", finish: "aborted", steps });
        } else if (e instanceof ProviderError) {
          send({ type: "error", message: e.message });
          send({ type: "done", finish: "error", steps });
        } else {
          send({ type: "error", message: (err as Error).message || "Unexpected error" });
          send({ type: "done", finish: "error", steps });
        }
      } finally {
        void startedAt;
        finish();
      }
    },
    cancel() {
      /* client aborted */
    },
  });

  return new Response(stream, {
    headers: {
      "Content-Type": "application/x-ndjson; charset=utf-8",
      "Cache-Control": "no-cache, no-transform",
      "X-Accel-Buffering": "no",
      Connection: "keep-alive",
    },
  });
}

export async function GET() {
  return json({ error: "Use POST" }, { status: 405 });
}
