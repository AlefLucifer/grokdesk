import "server-only";
import { NextRequest } from "next/server";

const SAFE = /^[a-zA-Z0-9_-]{6,80}$/;

/** Per-visitor data namespace. The client generates it once and sends it as a header. */
export function sessionId(req: NextRequest): string {
  const header = req.headers.get("x-gd-session") || req.nextUrl.searchParams.get("sid") || "";
  if (SAFE.test(header)) return header;
  const cookie = req.cookies.get("gd_sid")?.value || "";
  if (SAFE.test(cookie)) return cookie;
  return "anon-public";
}

export function accessRequired() {
  return Boolean(process.env.ACCESS_CODE);
}

/** Optional shared-secret gate for public deployments. */
export function authorized(req: NextRequest): boolean {
  const code = process.env.ACCESS_CODE;
  if (!code) return true;
  const provided = req.headers.get("x-gd-access") || "";
  if (!provided) return false;
  // constant-time compare
  const a = Buffer.from(provided);
  const b = Buffer.from(code);
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}

export function unauthorized() {
  return json({ error: "Access code required", code: "access_required" }, { status: 401 });
}

export function json(data: unknown, init?: ResponseInit) {
  return Response.json(data, {
    ...init,
    headers: {
      "Cache-Control": "no-store",
      ...(init?.headers || {}),
    },
  });
}

export function bad(message: string, status = 400) {
  return json({ error: message }, { status });
}
