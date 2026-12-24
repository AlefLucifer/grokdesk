import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import {
  deleteWorkspaceFile,
  getWorkspace,
  listWorkspace,
  normalizePath,
  writeWorkspaceFile,
} from "@/lib/server/state";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const path = req.nextUrl.searchParams.get("path");
  const raw = req.nextUrl.searchParams.get("raw") === "1";

  if (!path) {
    const files = await listWorkspace(sid);
    return json({
      files: files.map((f) => ({
        path: f.path,
        kind: f.kind,
        size: f.size,
        language: f.language,
        updatedAt: f.updatedAt,
        createdAt: f.createdAt,
        source: f.source,
        // include short text inline, large files are fetched by path
        content: f.size < 120_000 && !f.content.startsWith("data:") ? f.content : undefined,
      })),
    });
  }

  const ws = await getWorkspace(sid);
  const file = ws[normalizePath(path)];
  if (!file) return bad("File not found", 404);

  if (file.content.startsWith("data:")) {
    const m = /^data:([^;]+);base64,(.*)$/s.exec(file.content);
    if (!m) return bad("Corrupt image data", 500);
    const bytes = Buffer.from(m[2], "base64");
    return new Response(new Uint8Array(bytes), {
      headers: {
        "Content-Type": m[1] || "application/octet-stream",
        "Cache-Control": "no-store",
        "Content-Disposition": raw ? "inline" : `inline; filename="${file.path.split("/").pop()}"`,
      },
    });
  }

  if (!raw && (file.kind === "text" || file.kind === "html" || file.kind === "svg" || file.language)) {
    return json({ file });
  }

  const type = file.kind === "svg" ? "image/svg+xml" : file.kind === "html" ? "text/html" : "text/plain";
  return new Response(file.content, {
    headers: { "Content-Type": `${type}; charset=utf-8`, "Cache-Control": "no-store" },
  });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: { path?: string; content?: string; kind?: string };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  if (!body.path) return bad("path required");
  try {
    const file = await writeWorkspaceFile(sid, body.path, body.content ?? "", {
      kind: (body.kind as never) || undefined,
      source: "user",
    });
    return json({ file: { ...file, content: undefined }, ok: true });
  } catch (err) {
    return bad((err as Error).message, 400);
  }
}

export async function DELETE(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const path = req.nextUrl.searchParams.get("path");
  if (!path) return bad("path required");
  await deleteWorkspaceFile(sid, path);
  return json({ ok: true });
}
