import "server-only";
import {
  activateProviderKey,
  getDailyUsage,
  listProviders,
  logUsage,
  providerKeyCandidates,
  recordProviderKeyFailure,
  recordProviderQuota,
} from "@/lib/server/state";
import { generateImage, ProviderError } from "@/lib/providers/client";
import { modelKind } from "@/lib/providers/catalog";

export interface ImageRequest {
  /** Prefer this provider (the Studio image provider or the chat model provider). */
  providerId?: string;
  /** Prefer this image model; otherwise the synced image catalog is used. */
  model?: string;
  prompt: string;
  size?: string;
  timeoutMs?: number;
  /** Overall budget across keys/models, so retries cannot exceed the function cap. */
  totalTimeoutMs?: number;
  /** Shared daily ledger ceiling; 0/undefined disables the check. */
  dailyTokenBudget?: number;
}

export interface ImageSuccess {
  dataUrl: string;
  remoteUrl?: string;
  providerId: string;
  providerName: string;
  model: string;
  keyId: string;
  keyLabel: string;
  attempts: number;
  notes: string[];
  /** Tokens the provider reported for the successful render (0 when unreported). */
  tokens: number;
}

export class ImageGenerationError extends Error {
  attempts: number;
  notes: string[];
  status?: number;
  constructor(message: string, attempts: number, notes: string[], status?: number) {
    super(message);
    this.name = "ImageGenerationError";
    this.attempts = attempts;
    this.notes = notes;
    this.status = status;
  }
}

/**
 * Only failures that fail *before* a render can be retried safely. Timeouts and
 * 5xx responses mean the provider may already have generated (and billed) the
 * image, so retrying would pay for the same picture twice. That is why this set
 * is much narrower than the chat retry set.
 */
function isSafeToRetry(status?: number) {
  return Boolean(status && [401, 402, 403, 429, 400, 404, 422].includes(status));
}

function looksLikeTimeout(message: string) {
  return /timeout|timed out|aborted|abort|deadline|ETIMEDOUT/i.test(message);
}

function isQuotaOrAuth(status: number) {
  return [401, 402, 403, 429].includes(status);
}

function isQuotaMessage(message: string) {
  return /quota|credit|insufficient|billing|balance|exceeded|no tokens|limit reached|token limit/i.test(message);
}

function isPolicy(message: string) {
  return /content.?policy|safety|moderation|rejected|nsfw|violat|blocked by/i.test(message);
}

function uniqueModels(ids: (string | undefined)[]) {
  return [...new Set(ids.filter((id): id is string => Boolean(id?.trim())).map((id) => id.trim()))];
}

/**
 * Build a small, ordered retry plan: the selected provider/model first, then
 * every other synced image model on that provider, then the other configured
 * media provider. Keys rotate inside each route.
 */
async function buildPlan(sid: string, req: ImageRequest) {
  const providers = (await listProviders(sid)).filter((p) => p.kind !== "demo" && p.enabled && p.hasKey);
  const preferred = req.providerId ? providers.find((p) => p.id === req.providerId) : undefined;
  const fallbackProviders = providers.filter((p) => p.id !== preferred?.id);
  const ordered = preferred ? [preferred, ...fallbackProviders] : fallbackProviders;
  const plan: { providerId: string; providerName: string; baseUrl: string; models: string[] }[] = [];
  for (const p of ordered) {
    const catalogImages = (p.models || [])
      .filter((m) => m.kind === "image" || modelKind(m.id) === "image")
      .map((m) => m.id);
    const envModel = process.env.IMAGE_MODEL;
    const models = uniqueModels([
      ...(p.id === preferred?.id && req.model ? [req.model] : []),
      ...(p.id === preferred?.id && req.model ? catalogImages.filter((id) => id !== req.model).slice(0, 2) : []),
      ...(req.model ? [] : catalogImages.slice(0, 3)),
      envModel,
    ]);
    if (models.length) plan.push({ providerId: p.id, providerName: p.name, baseUrl: p.baseUrl, models });
    if (plan.length >= 2) break;
  }
  return plan;
}

export async function generateImageReliable(sid: string, req: ImageRequest): Promise<ImageSuccess> {
  if (req.dailyTokenBudget && req.dailyTokenBudget > 0) {
    const spent = (await getDailyUsage(sid).catch(() => ({ tokens: 0 }))).tokens;
    if (spent >= req.dailyTokenBudget) {
      throw new ImageGenerationError(
        `Daily token cap reached (${spent.toLocaleString("en-US")} / ${req.dailyTokenBudget.toLocaleString("en-US")}). Raise it in Settings or wait until tomorrow.`,
        0,
        []
      );
    }
  }
  const plan = await buildPlan(sid, req);
  if (!plan.length) {
    throw new ImageGenerationError(
      "No image model is configured. Sync a provider with image models in Settings, then pick one in Studio (or set IMAGE_MODEL).",
      0,
      []
    );
  }
  const notes: string[] = [];
  const failedKeys = new Set<string>();
  let attempts = 0;
  // A second render is only allowed against a different key/model after a
  // failure that cannot have produced a billable image. Otherwise one click can
  // silently cost several generations.
  const MAX_ATTEMPTS = 2;
  let lastStatus: number | undefined;
  const deadline = Date.now() + (req.totalTimeoutMs ?? 180_000);

  for (const route of plan) {
    const keys = await providerKeyCandidates(sid, route.providerId);
    if (!keys.length) {
      notes.push(`${route.providerName}: no usable API key (all disabled or at their limit)`);
      continue;
    }
    for (const model of route.models) {
      for (const key of keys) {
        const keyTag = `${route.providerId}:${key.id}`;
        if (failedKeys.has(keyTag)) continue;
        if (attempts >= MAX_ATTEMPTS || Date.now() >= deadline) break;
        attempts++;
        let imageTokens = 0;
        const attemptTimeout = Math.max(15_000, Math.min(req.timeoutMs ?? 80_000, deadline - Date.now()));
        try {
          const dataUrl = await generateImage({
            baseUrl: route.baseUrl,
            apiKey: key.apiKey,
            model,
            prompt: req.prompt,
            size: req.size,
            timeoutMs: attemptTimeout,
            onHeaders: (headers) => {
              void recordProviderQuota(sid, route.providerId, key.id, headers).catch(() => {});
            },
            onUsage: (tokens) => {
              imageTokens = tokens;
            },
          });
          await activateProviderKey(sid, route.providerId, key.id).catch(() => {});
          await logUsage(sid, {
            at: Date.now(),
            providerId: route.providerId,
            model,
            promptTokens: 0,
            completionTokens: imageTokens,
            savedTokens: 0,
            keyId: key.id,
            keyLabel: key.label,
            kind: "image",
          }).catch(() => {});
          return {
            dataUrl,
            remoteUrl: dataUrl.startsWith("data:") ? undefined : dataUrl,
            providerId: route.providerId,
            providerName: route.providerName,
            model,
            keyId: key.id,
            keyLabel: key.label,
            attempts,
            notes,
            tokens: imageTokens,
          };
        } catch (err) {
          const pe = err as ProviderError;
          lastStatus = pe.status;
          const detail = (err as Error).message || "unknown error";
          notes.push(`${route.providerName} · ${model} · ${key.label}: ${detail.slice(0, 220)}`);
          if (isPolicy(detail)) {
            throw new ImageGenerationError(
              `The image model rejected this prompt: ${detail.slice(0, 400)}`,
              attempts,
              notes,
              pe.status
            );
          }
          const quotaProblem = isQuotaMessage(detail);
          if ((pe.status && isQuotaOrAuth(pe.status)) || quotaProblem) {
            failedKeys.add(keyTag);
            await recordProviderKeyFailure(sid, route.providerId, key.id, detail).catch(() => {});
          }
          if (!isSafeToRetry(pe.status) && !quotaProblem) {
            // Timeout / 5xx / network: the provider may already be rendering and
            // charging for this image. Surface the failure instead of paying twice.
            throw new ImageGenerationError(
              `${
                looksLikeTimeout(detail)
                  ? "The image provider did not answer in time and may still finish this render, so it was not retried (a retry could be billed twice)."
                  : "The image provider failed, so Darli did not retry automatically to avoid a duplicate charge."
              } ${detail.slice(0, 300)}`,
              attempts,
              notes,
              pe.status
            );
          }
          if (pe.status && !isQuotaOrAuth(pe.status) && !quotaProblem) {
            // A model-specific 400/404 should not burn the other keys.
            break;
          }
        }
      }
      if (attempts >= MAX_ATTEMPTS || Date.now() >= deadline) break;
    }
    if (attempts >= MAX_ATTEMPTS || Date.now() >= deadline) break;
  }

  const last = notes[notes.length - 1] || "The provider returned no image.";
  throw new ImageGenerationError(
    `Image generation failed after ${attempts} attempt${attempts === 1 ? "" : "s"}. ${last}`,
    attempts,
    notes,
    lastStatus
  );
}
