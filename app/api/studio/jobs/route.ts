import { NextRequest, after } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { getStudioJobs, putStudioJob } from "@/lib/server/state";
import type { StudioJob } from "@/lib/types";
import { runStudioJob } from "@/lib/studio/jobs";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 300;

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const jobs = await getStudioJobs(sid);
  return json({ jobs });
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
    dailyTokenBudget?: number;
  };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  const prompt = (body.prompt || "").trim().slice(0, 8000);
  if (!prompt) return bad("prompt required");
  const now = Date.now();
  const job: StudioJob = {
    id: `job_${crypto.randomUUID().replace(/-/g, "").slice(0, 20)}`,
    sid,
    kind: body.kind === "video" ? "video" : "image",
    prompt,
    aspect: body.aspect === "landscape" || body.aspect === "portrait" ? body.aspect : "square",
    source: body.engine === "code" ? "code" : "model",
    providerId: body.providerId,
    model: body.model,
    mediaProviderId: body.mediaProviderId,
    mediaModel: body.mediaModel,
    dailyTokenBudget: Math.max(0, Math.round(body.dailyTokenBudget || 0)),
    status: "queued",
    createdAt: now,
    updatedAt: now,
  };
  await putStudioJob(sid, job);

  // The response returns immediately. The generation survives navigation and
  // the client can resume by polling GET /api/studio/jobs?  id=<job.id>.
  after(async () => {
    await runStudioJob(job);
  });

  return json({ job }, { status: 202 });
}
