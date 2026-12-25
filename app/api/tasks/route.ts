import { NextRequest } from "next/server";
import { bad, json, sessionId, authorized, unauthorized } from "@/lib/server/session";
import { deleteSchedule, getSchedules, putSchedule } from "@/lib/server/state";
import { registerSession, runSchedule } from "@/lib/tasks/runner";
import type { Schedule } from "@/lib/types";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";
export const maxDuration = 300;

export async function GET(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  return json({ tasks: await getSchedules(sid) });
}

export async function POST(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  let body: {
    action?: "create" | "update" | "run" | "toggle";
    id?: string;
    name?: string;
    prompt?: string;
    providerId?: string;
    model?: string;
    everyMinutes?: number;
    enabled?: boolean;
  };
  try {
    body = await req.json();
  } catch {
    return bad("Invalid JSON");
  }
  const existing = (await getSchedules(sid)).find((t) => t.id === body.id);

  if (body.action === "run") {
    if (!existing) return bad("Task not found", 404);
    const updated = await runSchedule(sid, existing);
    return json({ task: updated, tasks: await getSchedules(sid) });
  }

  if (body.action === "toggle") {
    if (!existing) return bad("Task not found", 404);
    const updated = { ...existing, enabled: Boolean(body.enabled) };
    await putSchedule(sid, updated);
    return json({ tasks: await getSchedules(sid) });
  }

  if (body.action === "update" || (body.id && existing)) {
    if (!existing) return bad("Task not found", 404);
    const updated: Schedule = {
      ...existing,
      name: body.name?.trim() || existing.name,
      prompt: body.prompt?.trim() || existing.prompt,
      providerId: body.providerId || existing.providerId,
      model: body.model || existing.model,
      everyMinutes: Math.max(5, Number(body.everyMinutes) || existing.everyMinutes),
      enabled: body.enabled ?? existing.enabled,
      nextRun: Date.now() + Math.max(5, Number(body.everyMinutes) || existing.everyMinutes) * 60_000,
    };
    await putSchedule(sid, updated);
    return json({ tasks: await getSchedules(sid) });
  }

  if (!body.name?.trim() || !body.prompt?.trim()) return bad("name and prompt are required");
  const everyMinutes = Math.max(5, Number(body.everyMinutes) || 60);
  const task: Schedule = {
    id: `task_${Date.now().toString(36)}`,
    name: body.name.trim().slice(0, 80),
    prompt: body.prompt.trim().slice(0, 4000),
    providerId: body.providerId || "freemodel",
    model: body.model || "gpt-5",
    everyMinutes,
    enabled: body.enabled ?? true,
    createdAt: Date.now(),
    runs: 0,
    nextRun: Date.now() + everyMinutes * 60_000,
  };
  await putSchedule(sid, task);
  await registerSession(sid);
  return json({ tasks: await getSchedules(sid), task });
}

export async function DELETE(req: NextRequest) {
  if (!authorized(req)) return unauthorized();
  const sid = sessionId(req);
  const id = req.nextUrl.searchParams.get("id");
  if (!id) return bad("id required");
  return json({ tasks: await deleteSchedule(sid, id) });
}
