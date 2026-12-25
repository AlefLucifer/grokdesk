import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { SCAFFOLDS, writeScaffold } from "@/lib/scaffolds";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  return json({
    templates: SCAFFOLDS.map((t) => ({
      id: t.id,
      name: t.name,
      kind: t.kind,
      stack: t.stack,
      description: t.description,
      files: Object.keys(t.files).length,
    })),
  });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: { template?: string; name?: string };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  if (!body.template) return bad("template required");
  try {
    const result = await writeScaffold(sid, body.template, body.name || "Darli Project");
    return json({
      ok: true,
      name: result.name,
      slug: result.slug,
      prefix: result.prefix,
      files: result.files,
      template: {
        id: result.template.id,
        name: result.template.name,
        kind: result.template.kind,
        stack: result.template.stack,
      },
    });
  } catch (err) {
    return bad((err as Error).message, 400);
  }
}
