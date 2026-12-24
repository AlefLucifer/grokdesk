import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { resolveProvider } from "@/lib/server/state";
import { complete, generateImage } from "@/lib/providers/client";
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

  const provider = await resolveProvider(sid, body.providerId || "freemodel");
  const persian = isPersian(prompt);

  if (kind === "image" && provider.kind !== "demo" && provider.apiKey && process.env.IMAGE_MODEL) {
    try {
      const dataUrl = await generateImage({
        baseUrl: provider.baseUrl,
        apiKey: provider.apiKey,
        model: process.env.IMAGE_MODEL,
        prompt,
        size: (body.aspect || "square") === "landscape" ? "1536x1024" : (body.aspect || "square") === "portrait" ? "1024x1536" : "1024x1024",
      });
      return json({ code: dataUrl, engine: `${provider.name} · ${process.env.IMAGE_MODEL}`, prompt, native: true });
    } catch {
      /* fall back to the SVG pipeline */
    }
  }

  if (provider.kind !== "demo" && provider.apiKey) {
    try {
      const result = await complete({
        baseUrl: provider.baseUrl,
        apiKey: provider.apiKey,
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
        return json({ code, engine: `${provider.name} · ${body.model || "gpt-5"}`, prompt });
      }
      if (kind === "image" && code && /<svg/i.test(code)) {
        return json({ code, engine: `${provider.name} · ${body.model || "gpt-5"}`, prompt });
      }
      // fall through to the deterministic engine when the model returns prose
    } catch {
      /* fall back */
    }
  }

  if (kind === "video") {
    return json({
      code: DEMO_VIDEO_HTML,
      engine: "Built-in canvas scene",
      prompt,
      note: "Add a provider key for a bespoke scene. This built-in scene is fully recordable.",
    });
  }
  return json({
    code: proceduralSvg(prompt, body.aspect || "square"),
    engine: "Procedural SVG engine",
    prompt,
    note: "Deterministic code-rendered art. Add an IMAGE_MODEL env var to route through a native image model.",
  });
}
