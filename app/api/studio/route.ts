import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { generateStudioResult, type StudioRequest } from "@/lib/studio/generate";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 300;

/**
 * Synchronous compatibility endpoint. The Studio UI uses /api/studio/jobs so
 * a generation is not lost when the tab closes; this route stays for scripts,
 * cron jobs and older clients.
 */
export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: StudioRequest;
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  const prompt = (body.prompt || "").trim().slice(0, 8000);
  if (!prompt) return bad("prompt required");
  try {
    const result = await generateStudioResult(sid, { ...body, prompt });
    return json(result);
  } catch (err) {
    return bad((err as Error).message, 502);
  }
}
