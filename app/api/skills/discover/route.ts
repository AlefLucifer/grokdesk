import { NextRequest } from "next/server";
import { json, authorized, unauthorized } from "@/lib/server/session";
import { discoverSkills } from "@/lib/skills/installer";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 30;

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const q = req.nextUrl.searchParams.get("q") || "";
  const result = await discoverSkills(q);
  return json(result);
}
