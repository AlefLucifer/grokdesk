import "server-only";
import { kvGet, kvSet } from "@/lib/server/kv";
import {
  getConnectors,
  getSchedules,
  putSchedule,
  resolveProvider,
  writeWorkspaceFile,
} from "@/lib/server/state";
import { complete } from "@/lib/providers/client";
import { demoCompletion } from "@/lib/providers/demo";
import { automationPrompt } from "@/lib/prompt";
import { logUsage, openConfig } from "@/lib/server/state";
import { httpJson } from "@/lib/connectors/http";
import { estimateTokens } from "@/lib/tokens";
import type { Schedule } from "@/lib/types";

const INDEX = "cron:sessions";

export async function registerSession(sid: string) {
  const list = (await kvGet<string[]>(INDEX)) ?? [];
  if (!list.includes(sid)) {
    list.push(sid);
    await kvSet(INDEX, list.slice(-500));
  }
}

export async function cronSessions() {
  return (await kvGet<string[]>(INDEX)) ?? [];
}

function slug(s: string) {
  return s.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 40) || "automation";
}

export async function notifyTelegram(sid: string, text: string) {
  const connectors = await getConnectors(sid);
  const tg = connectors.find((c) => c.type === "telegram" && c.status === "connected");
  if (!tg) return false;
  const cfg = openConfig(tg);
  if (!cfg.chatId) return false;
  try {
    await httpJson(`https://api.telegram.org/bot${cfg.token}/sendMessage`, {
      method: "POST",
      body: { chat_id: cfg.chatId, text: text.slice(0, 3800), parse_mode: "HTML" },
    });
    return true;
  } catch {
    return false;
  }
}

export async function runSchedule(sid: string, schedule: Schedule): Promise<Schedule> {
  const started = Date.now();
  const provider = await resolveProvider(sid, schedule.providerId || "freemodel");
  let text = "";
  let error: string | undefined;

  if (provider.kind === "demo" || !provider.apiKey) {
    text = `# ${schedule.name} — demo run\n\nRan at ${new Date().toISOString()} on the Demo Engine.\n\n**Task:** ${schedule.prompt}\n\n> Add a FreeModel or AnyModel API key in Settings to execute this automation against a real frontier model. The scheduler, workspace output and Telegram notification path are fully wired.`;
  } else {
    try {
      const messages = [
        { role: "system" as const, content: automationPrompt() },
        {
          role: "user" as const,
          content: `${schedule.prompt}\n\nDate: ${new Date().toISOString()}`,
        },
      ];
      const result = await complete({
        baseUrl: provider.baseUrl,
        apiKey: provider.apiKey,
        model: schedule.model || "gpt-5",
        messages,
        temperature: 0.4,
        maxTokens: 1800,
        timeoutMs: 120_000,
      });
      text = result.text.trim() || "The model returned an empty response.";
      await logUsage(sid, {
        at: Date.now(),
        providerId: provider.id,
        model: schedule.model || "gpt-5",
        promptTokens: result.usage.prompt,
        completionTokens: result.usage.completion,
        savedTokens: 0,
        keyId: provider.keyId,
        keyLabel: provider.keyLabel,
        kind: "task",
      }).catch(() => {});
    } catch (err) {
      error = (err as Error).message;
      text = `# ${schedule.name} — run failed\n\n${error}`;
    }
  }

  const date = new Date().toISOString().slice(0, 10);
  const path = `automations/${slug(schedule.name)}-${date}.md`;
  try {
    await writeWorkspaceFile(sid, path, `${text}\n\n---\n_run ${new Date(started).toISOString()} · ${schedule.model || "demo"} · ${estimateTokens(text)} tokens_\n`, {
      kind: "text",
      source: "automation",
    });
  } catch {
    /* workspace full */
  }

  await notifyTelegram(sid, `<b>${escapeHtml(schedule.name)}</b>\n${escapeHtml(text.slice(0, 1200))}`).catch(() => false);

  const nextRun = Date.now() + Math.max(5, schedule.everyMinutes) * 60_000;
  const updated: Schedule = {
    ...schedule,
    lastRun: started,
    lastStatus: error ? "error" : "ok",
    lastResult: `${text.slice(0, 1200)}${text.length > 1200 ? "…" : ""}`,
    runs: (schedule.runs || 0) + 1,
    nextRun,
  };
  await putSchedule(sid, updated);
  return updated;
}

export async function runDueSchedules(limit = 3) {
  const sids = await cronSessions();
  const results: { sid: string; schedule: string; status: string; error?: string }[] = [];
  let ran = 0;
  for (const sid of sids) {
    if (ran >= limit) break;
    const schedules = await getSchedules(sid);
    for (const s of schedules) {
      if (ran >= limit) break;
      if (!s.enabled) continue;
      const due = (s.nextRun ?? 0) <= Date.now();
      if (!due) continue;
      try {
        const updated = await runSchedule(sid, s);
        results.push({ sid, schedule: updated.name, status: "ok" });
      } catch (err) {
        results.push({ sid, schedule: s.name, status: "error", error: (err as Error).message });
      }
      ran++;
    }
  }
  return results;
}

function escapeHtml(s: string) {
  return s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
}
