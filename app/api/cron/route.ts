import { NextRequest } from "next/server";
import { json, bad } from "@/lib/server/session";
import { runDueSchedules } from "@/lib/tasks/runner";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 300;

function authorised(req: NextRequest) {
  const secret = process.env.CRON_SECRET;
  if (!secret) return true; // unauthenticated local/dev runs
  const header = req.headers.get("authorization") || "";
  return header === `Bearer ${secret}`;
}

export async function GET(req: NextRequest) {
  if (!authorised(req)) return bad("Unauthorized", 401);
  const results = await runDueSchedules(3);
  return json({ ok: true, ran: results.length, results, at: new Date().toISOString() });
}

export async function POST(req: NextRequest) {
  return GET(req);
}
