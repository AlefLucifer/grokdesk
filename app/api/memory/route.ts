import { NextRequest } from "next/server";
import { json, bad, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { addMemory, deleteMemory, getMemories } from "@/lib/server/state";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  return json({ memories: await getMemories(sid) });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: { text?: string };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  const text = body.text?.trim().slice(0, 600);
  if (!text) return bad("Memory text is required");
  const item = {
    id: `m_${Date.now().toString(36)}${Math.random().toString(36).slice(2, 5)}`,
    text,
    createdAt: Date.now(),
  };
  await addMemory(sid, item);
  return json({ memories: await getMemories(sid), memory: item, message: "Saved to long-term memory" });
}

export async function DELETE(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const id = req.nextUrl.searchParams.get("id");
  if (!id) return bad("id is required");
  const memories = await deleteMemory(sid, id);
  return json({ memories, message: "Memory removed" });
}
