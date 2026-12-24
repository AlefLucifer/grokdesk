import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { getStudioJob } from "@/lib/server/state";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest, { params }: { params: Promise<{ id: string }> }) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const { id } = await params;
  const job = await getStudioJob(sid, id);
  if (!job) return bad("Job not found", 404);
  return json({ job });
}
