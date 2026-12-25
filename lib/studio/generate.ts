import "server-only";
import { resolveProvider } from "@/lib/server/state";
import { complete, generateVideo } from "@/lib/providers/client";
import { generateImageReliable } from "@/lib/providers/media";
import { studioPrompt } from "@/lib/prompt";
import { proceduralSvg } from "@/lib/tools/art";
import { DEMO_VIDEO_HTML } from "@/lib/providers/demo-assets";
import { isPersian } from "@/lib/utils";

export type StudioKind = "image" | "video";
export type StudioEngine = "auto" | "model" | "code";
export type StudioAspect = "square" | "landscape" | "portrait";

export interface StudioRequest {
  kind?: StudioKind;
  prompt: string;
  providerId?: string;
  model?: string;
  mediaProviderId?: string;
  mediaModel?: string;
  engine?: StudioEngine;
  aspect?: StudioAspect;
  dailyTokenBudget?: number;
}

export interface StudioResult {
  code: string;
  url?: string;
  engine: string;
  prompt: string;
  native?: boolean;
  mediaKind?: StudioKind;
  note?: string;
  /** Workspace path when Darli persisted the rendered bytes/code. */
  filePath?: string;
  saved?: boolean;
}

function extractFence(text: string, langs: string[]) {
  for (const lang of langs) {
    const re = new RegExp("```" + lang + "\\s*\\n([\\s\\S]*?)```", "i");
    const m = re.exec(text);
    if (m) return m[1].trim();
  }
  const any = /```(?:html|svg|xml)?\s*\n([\s\S]*?)```/i.exec(text);
  if (any) return any[1].trim();
  if (/<svg[\s\S]*<\/svg>/i.test(text)) return text.match(/<svg[\s\S]*<\/svg>/i)![0];
  if (/<!doctype html|<html/i.test(text)) return text;
  return "";
}

/**
 * Resolve the provider/model pair that should actually render media.
 * Exported so the UI can explain why a native model was or was not used.
 */
export async function resolveMediaRoute(
  sid: string,
  req: StudioRequest
): Promise<{
  codeProvider: Awaited<ReturnType<typeof resolveProvider>>;
  mediaProvider: Awaited<ReturnType<typeof resolveProvider>>;
  mediaModel: string;
  nativeNote: string;
}> {
  const kind: StudioKind = req.kind === "video" ? "video" : "image";
  const codeProvider = await resolveProvider(sid, req.providerId || "freemodel");
  let mediaProvider = codeProvider;
  if (req.mediaProviderId && req.mediaProviderId !== codeProvider.id) {
    mediaProvider = await resolveProvider(sid, req.mediaProviderId);
  } else if (!req.mediaProviderId && (codeProvider.kind === "demo" || !codeProvider.apiKey)) {
    for (const id of ["anymodel", "freemodel"]) {
      const candidate = await resolveProvider(sid, id);
      if (candidate.kind !== "demo" && candidate.apiKey) {
        mediaProvider = candidate;
        break;
      }
    }
  }
  const mediaModel =
    req.mediaModel?.trim() ||
    (kind === "image" ? process.env.IMAGE_MODEL : process.env.VIDEO_MODEL) ||
    "";
  let nativeNote = "";
  if (mediaModel && mediaProvider.kind !== "demo" && !mediaProvider.apiKey) {
    nativeNote = `No API key for ${mediaProvider.name} — the code engine will render instead.`;
  }
  return { codeProvider, mediaProvider, mediaModel, nativeNote };
}

/**
 * One generation, no HTTP assumptions. Does not persist by itself: the job
 * runner saves the result so a navigation away from Studio cannot lose it.
 */
export async function generateStudioResult(sid: string, req: StudioRequest): Promise<StudioResult> {
  const kind: StudioKind = req.kind === "video" ? "video" : "image";
  const prompt = req.prompt.trim();
  const { codeProvider, mediaProvider, mediaModel, nativeNote: routeNote } = await resolveMediaRoute(sid, req);
  let nativeNote = routeNote;
  const persian = isPersian(prompt);
  const aspect = req.aspect || "square";
  const size = aspect === "landscape" ? "1280x720" : aspect === "portrait" ? "720x1280" : "1024x1024";
  const videoSize = aspect === "portrait" ? "720x1280" : aspect === "square" ? "1024x1024" : "1280x720";
  const engineMode = req.engine || "auto";
  const model = req.model || "gpt-5";
  // A selected media model is a promise: if it fails we surface the error
  // instead of quietly saving a procedural placeholder as if it were the image.
  const strictMedia = mediaProvider.kind !== "demo" && (Boolean(mediaModel) || engineMode === "model");

  if (engineMode === "model" && kind === "image" && !mediaModel) {
    throw new Error("Pick an image model in Studio before using the model engine.");
  }
  if (engineMode !== "code" && strictMedia && (!mediaProvider.apiKey || mediaProvider.kind === "demo")) {
    throw new Error(
      nativeNote || `No usable API key for ${mediaProvider.name}. Add a key in Settings, then retry the image.`
    );
  }

  if (engineMode !== "code" && mediaModel && mediaProvider.kind !== "demo" && mediaProvider.apiKey) {
    if (kind === "image") {
      try {
        const generated = await generateImageReliable(sid, {
          providerId: mediaProvider.id,
          model: mediaModel,
          prompt,
          size,
          // Keep key rotation + model retry inside the 180s function cap.
          timeoutMs: 65_000,
          totalTimeoutMs: 140_000,
          dailyTokenBudget: req.dailyTokenBudget,
        });
        return {
          code: generated.dataUrl.startsWith("data:image/") ? generated.dataUrl : "",
          url: generated.remoteUrl,
          engine: `${generated.providerName} · ${generated.model}`,
          prompt,
          native: true,
          mediaKind: "image",
          note: [
            generated.attempts > 1
              ? `Succeeded on attempt ${generated.attempts}${generated.keyLabel ? ` with ${generated.keyLabel}` : ""}.`
              : "",
            generated.tokens > 0
              ? `Provider reported ${generated.tokens.toLocaleString("en-US")} tokens for this render (billed by pixels, not by prompt).`
              : "",
          ]
            .filter(Boolean)
            .join(" ") || undefined,
        };
      } catch (err) {
        if (strictMedia) throw err;
        nativeNote = `Native image model failed (${(err as Error).message.slice(0, 220)}). Fell back to the code engine.`;
      }
    } else {
      try {
        const video = await generateVideo({
          baseUrl: mediaProvider.baseUrl,
          apiKey: mediaProvider.apiKey,
          model: mediaModel,
          prompt,
          size: videoSize,
          seconds: 8,
        });
        return {
          code: video.dataUrl || "",
          url: video.url,
          engine: `${mediaProvider.name} · ${mediaModel}`,
          prompt,
          native: true,
          mediaKind: "video",
          note: video.url ? "Hosted video URL from the provider. Click Save to keep the link." : undefined,
        };
      } catch (err) {
        if (strictMedia) throw err;
        nativeNote = `Native video model failed (${(err as Error).message.slice(0, 220)}). Fell back to the code engine.`;
      }
    }
  }

  if (codeProvider.kind !== "demo" && codeProvider.apiKey) {
    try {
      const result = await complete({
        baseUrl: codeProvider.baseUrl,
        apiKey: codeProvider.apiKey,
        model,
        messages: [
          { role: "system", content: studioPrompt(kind, persian) },
          { role: "user", content: prompt },
        ],
        temperature: 0.8,
        maxTokens: 6000,
        // Keep the whole background job inside the 180s function budget.
        timeoutMs: 60_000,
      });
      const code = extractFence(result.text, kind === "video" ? ["html"] : ["svg", "xml"]);
      if (kind === "video" && code && /<canvas/i.test(code)) {
        return { code, engine: `${codeProvider.name} · ${model}`, prompt, mediaKind: "video", note: nativeNote || undefined };
      }
      if (kind === "image" && code && /<svg/i.test(code)) {
        return { code, engine: `${codeProvider.name} · ${model}`, prompt, mediaKind: "image", note: nativeNote || undefined };
      }
    } catch {
      /* deterministic fallback below */
    }
  }

  if (kind === "video") {
    return {
      code: DEMO_VIDEO_HTML,
      engine: "Built-in canvas scene",
      prompt,
      mediaKind: "video",
      note:
        nativeNote ||
        "No native video model selected. This canvas scene is real, recordable code — pick a synced video model in Studio for native MP4 generation.",
    };
  }
  return {
    code: proceduralSvg(prompt, aspect),
    engine: "Procedural SVG engine",
    prompt,
    mediaKind: "image",
    note: nativeNote || "Deterministic code-rendered art. Select a synced image model in Studio for native generation.",
  };
}
