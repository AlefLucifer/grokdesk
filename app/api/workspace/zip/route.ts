import { NextRequest } from "next/server";
import { authorized, unauthorized } from "@/lib/server/session";
import { sessionId } from "@/lib/server/session";
import { getWorkspace } from "@/lib/server/state";
import { buildZip } from "@/lib/zip";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

const MAX_TOTAL = 30_000_000;

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const ws = await getWorkspace(sid);
  const entries: { path: string; data: Buffer; mtime: number }[] = [];
  let total = 0;

  for (const file of Object.values(ws)) {
    let data: Buffer;
    const match = /^data:([^;]+);base64,(.*)$/s.exec(file.content);
    if (match) {
      data = Buffer.from(match[2], "base64");
    } else {
      data = Buffer.from(file.content, "utf8");
    }
    if (total + data.length > MAX_TOTAL) break;
    total += data.length;
    entries.push({ path: file.path, data, mtime: file.updatedAt });
  }

  const zip = buildZip(entries);
  return new Response(new Uint8Array(zip), {
    headers: {
      "Content-Type": "application/zip",
      "Content-Disposition": 'attachment; filename="darli-workspace.zip"',
      "Content-Length": String(zip.length),
      "Cache-Control": "no-store",
    },
  });
}
