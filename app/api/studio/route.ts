import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { resolveProvider } from "@/lib/server/state";
import { complete, generateImage, generateVideo } from "@/lib/providers/client";
import { studioPrompt } from "@/lib/prompt";
import { proceduralSvg } from "@/lib/tools/art";
import { DEMO_VIDEO_HTML } from "@/lib/providers/demo-assets";
import { isPersian } from "@/lib/utils";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 180;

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

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: {
    kind?: "image" | "video";
    prompt?: string;
    providerId?: string;
    model?: string;
    mediaProviderId?: string;
    mediaModel?: string;
    engine?: "auto" | "model" | "code";
    aspect?: "square" | "landscape" | "portrait";
  };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  const kind = body.kind === "video" ? "video" : "image";
  const prompt = (body.prompt || "").trim();
  if (!prompt) return bad("prompt required");

  const codeProvider = await resolveProvider(sid, body.providerId || "freemodel");
  let mediaProvider = codeProvider;
  if (body.mediaProviderId && body.mediaProviderId !== codeProvider.id) {
    mediaProvider = await resolveProvider(sid, body.mediaProviderId);
  } else if (!body.mediaProviderId && (codeProvider.kind === "demo" || !codeProvider.apiKey)) {
    // IMAGE_MODEL / VIDEO_MODEL env fallback: use the first real provider that
    // actually has a key, even if the chat provider is the Demo Engine.
    for (const id of ["anymodel", "freemodel"]) {
      const candidate = await resolveProvider(sid, id);
      if (candidate.kind !== "demo" && candidate.apiKey) {
        mediaProvider = candidate;
        break;
      }
    }
  }
  const persian = isPersian(prompt);
  const size =
    (body.aspect || "square") === "landscape"
      ? "1536x1024"
      : (body.aspect || "square") === "portrait"
        ? "1024x1536"
        : "1024x1024";
  const videoSize =
    (body.aspect || "square") === "portrait" ? "720x1280" : (body.aspect || "square") === "square" ? "1024x1024" : "1280x720";
  const engineMode = body.engine || "auto";
  const mediaModel = body.mediaModel?.trim() || (kind === "image" ? process.env.IMAGE_MODEL : process.env.VIDEO_MODEL) || "";
  let nativeNote = "";

  // ── Native media model path ────────────────────────────────────────────────
  if (engineMode !== "code" && mediaModel && mediaProvider.kind !== "demo") {
    if (!mediaProvider.apiKey) {
      nativeNote = `No API key for ${mediaProvider.name} — used the code engine instead.`;
    } else if (kind === "image") {
      try {
        const dataUrl = await generateImage({
          baseUrl: mediaProvider.baseUrl,
          apiKey: mediaProvider.apiKey,
          model: mediaModel,
          prompt,
          size,
        });
        return json({
          code: dataUrl.startsWith("data:image/") ? dataUrl : "",
          url: dataUrl.startsWith("data:image/") ? undefined : dataUrl,
          engine: `${mediaProvider.name} · ${mediaModel}`,
          prompt,
          native: true,
          mediaKind: "image",
        });
      } catch (err) {
        nativeNote = `Native image model failed (${(err as Error).message.slice(0, 180)}). Fell back to the code engine.`;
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
        return json({
          code: video.dataUrl || "",
          url: video.url,
          engine: `${mediaProvider.name} · ${mediaModel}`,
          prompt,
          native: true,
          mediaKind: "video",
          note: video.url ? "Hosted video URL from the provider. Download it to keep a permanent copy." : undefined,
        });
      } catch (err) {
        nativeNote = `Native video model failed (${(err as Error).message.slice(0, 220)}). Fell back to the code engine.`;
      }
    }
  }

  // ── Code engine path (LLM writes SVG/HTML, deterministic fallback) ─────────
  if (codeProvider.kind !== "demo" && codeProvider.apiKey) {
    try {
      const result = await complete({
        baseUrl: codeProvider.baseUrl,
        apiKey: codeProvider.apiKey,
        model: body.model || "gpt-5",
        messages: [
          { role: "system", content: studioPrompt(kind, persian) },
          { role: "user", content: prompt },
        ],
        temperature: 0.8,
        maxTokens: 6000,
        timeoutMs: 150_000,
      });
      const code = extractFence(result.text, kind === "video" ? ["html"] : ["svg", "xml"]);
      if (kind === "video" && code && /<canvas/i.test(code)) {
        return json({ code, engine: `${codeProvider.name} · ${body.model || "gpt-5"}`, prompt, note: nativeNote || undefined });
      }
      if (kind === "image" && code && /<svg/i.test(code)) {
        return json({ code, engine: `${codeProvider.name} · ${body.model || "gpt-5"}`, prompt, note: nativeNote || undefined });
      }
    } catch {
      /* deterministic fallback below */
    }
  }

  if (kind === "video") {
    return json({
      code: DEMO_VIDEO_HTML,
      engine: "Built-in canvas scene",
      prompt,
      note:
        nativeNote ||
        "No native video model selected. This canvas scene is real, recordable code — pick a synced video model in Studio for native MP4 generation.",
    });
  }
  return json({
    code: proceduralSvg(prompt, body.aspect || "square"),
    engine: "Procedural SVG engine",
    prompt,
    note: nativeNote || "Deterministic code-rendered art. Select a synced image model in Studio for native generation.",
  });
}
