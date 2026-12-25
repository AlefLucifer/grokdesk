import { NextRequest } from "next/server";
import { accessRequired, authorized, json, bad } from "@/lib/server/session";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest) {
  return json({ required: accessRequired(), ok: authorized(req) });
}

export async function POST(req: NextRequest) {
  if (!accessRequired()) return json({ ok: true, required: false });
  let body: { code?: string };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  const code = process.env.ACCESS_CODE!;
  if ((body.code || "") === code) {
    const res = json({ ok: true, required: true });
    res.headers.set("Set-Cookie", `gd_access=${encodeURIComponent(code)}; Path=/; HttpOnly; SameSite=Lax; Max-Age=2592000; Secure`);
    return res;
  }
  return json({ ok: false, error: "Invalid access code" }, { status: 401 });
}
