"use client";

import { useMemo, useState } from "react";
import {
  CalendarClock,
  ChevronDown,
  Clock,
  Loader2,
  Play,
  Plus,
  Timer,
  Trash2,
  X,
  Zap,
} from "lucide-react";
import { useResource } from "@/lib/client/hooks";
import { useI18n } from "@/lib/i18n";
import type { ProviderInfo, Schedule } from "@/lib/types";
import { api } from "@/lib/client/api";
import { PageHeader, PageShell } from "@/components/page-header";
import { useToast } from "@/components/toast";
import { cn, formatClock, timeAgo } from "@/lib/utils";

export default function TasksPage() {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { data, refresh } = useResource<{ tasks: Schedule[] }>("/api/tasks");
  const { data: providerData } = useResource<{ providers: ProviderInfo[] }>("/api/providers");
  const [creating, setCreating] = useState(false);
  const [running, setRunning] = useState<string | null>(null);
  const [expanded, setExpanded] = useState<string | null>(null);
  const [form, setForm] = useState({
    name: "",
    prompt: "",
    everyMinutes: 60,
    providerId: "freemodel",
    model: "gpt-5",
  });

  const tasks = data?.tasks ?? [];
  const providerOptions = useMemo(() => {
    const list = providerData?.providers ?? [];
    return list.flatMap((p) => p.models.slice(0, 40).map((m) => ({ provider: p.id, name: p.name, model: m.id, hasKey: p.hasKey })));
  }, [providerData]);
  const activeCount = tasks.filter((x) => x.enabled).length;

  const create = async () => {
    if (!form.name.trim() || !form.prompt.trim()) return;
    try {
      await api("/api/tasks", { method: "POST", body: JSON.stringify(form) });
      await refresh();
      setCreating(false);
      setForm({ name: "", prompt: "", everyMinutes: 60, providerId: form.providerId, model: form.model });
      toast(locale === "fa" ? "اتوماسیون ساخته شد" : "Automation created", "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const toggle = async (task: Schedule) => {
    try {
      await api("/api/tasks", { method: "POST", body: JSON.stringify({ action: "toggle", id: task.id, enabled: !task.enabled }) });
      await refresh();
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const run = async (task: Schedule) => {
    setRunning(task.id);
    try {
      await api("/api/tasks", { method: "POST", body: JSON.stringify({ action: "run", id: task.id }) });
      await refresh();
      setExpanded(task.id);
      toast(locale === "fa" ? "اجرا شد" : "Run completed", "success");
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setRunning(null);
    }
  };

  const remove = async (task: Schedule) => {
    try {
      await api(`/api/tasks?id=${task.id}`, { method: "DELETE" });
      await refresh();
      toast(t("deleted"), "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  return (
    <PageShell>
      <PageHeader
        icon={<Timer className="size-4" />}
        title={t("tasksTitle")}
        subtitle={t("tasksSub")}
        actions={
          <button onClick={() => setCreating(true)} className="btn btn-primary !py-1.5 !text-[11.5px]">
            <Plus className="size-3.5" /> {t("newAutomation")}
          </button>
        }
      />

      <div className="mb-5 grid gap-2.5 sm:grid-cols-3">
        <Info icon={CalendarClock} label={locale === "fa" ? "زمان‌بندی" : "Scheduler"} value={locale === "fa" ? "کرون بیرونی · هر ۱۵ دقیقه" : "External cron · 15 min"} hint={locale === "fa" ? "Supabase pg_cron · پشتیبان روزانه ورکل" : "Supabase pg_cron · Vercel daily fallback"} />
        <Info icon={Zap} label={locale === "fa" ? "فعال" : "Active"} value={String(activeCount)} hint={`${tasks.length} ${locale === "fa" ? "کل" : "total"}`} />
        <Info icon={Clock} label={locale === "fa" ? "خروجی" : "Output"} value="Workspace" hint="automations/*.md + Telegram" />
      </div>

      {!tasks.length ? (
        <div className="rounded-2xl border border-dashed border-white/[0.09] bg-white/[0.01] px-6 py-14 text-center">
          <Timer className="mx-auto mb-3 size-8 text-ink-400/30" />
          <p className="text-[13px] font-medium text-ink-200">{locale === "fa" ? "هنوز اتوماسیونی نیست" : "No automations yet"}</p>
          <p className="mx-auto mt-1 max-w-md text-[11.5px] leading-relaxed text-ink-400">
            {locale === "fa"
              ? "یک ایجنت زمان‌بندی‌شده بسازید تا ۲۴/۷ کار کند: خلاصه اخبار، بررسی ریپو، گزارش فروش، پاسخ به تلگرام و…"
              : "Schedule an agent to work 24/7: daily digests, repo audits, uptime reports, Telegram replies and more."}
          </p>
          <button onClick={() => setCreating(true)} className="btn btn-primary mx-auto mt-4 !text-[11.5px]">
            <Plus className="size-3.5" /> {t("newAutomation")}
          </button>
        </div>
      ) : (
        <div className="flex flex-col gap-2">
          {tasks.map((task) => (
            <div key={task.id} className="rounded-xl border border-white/[0.07] bg-white/[0.015]">
              <div className="flex flex-wrap items-center gap-3 px-3.5 py-3">
                <button
                  onClick={() => toggle(task)}
                  className={cn("relative h-[18px] w-8 shrink-0 rounded-full p-0.5 transition-colors", task.enabled ? "bg-emerald-500/70" : "bg-white/10")}
                  aria-label={task.enabled ? t("paused") : t("active")}
                >
                  <span className={cn("block size-3.5 rounded-full bg-white shadow transition-transform", task.enabled && "translate-x-3.5 rtl:-translate-x-3.5")} />
                </button>
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="text-[12.5px] font-medium text-ink-100">{task.name}</h3>
                    <span className={cn("rounded-full px-1.5 py-0.5 text-[9px]", task.enabled ? "bg-emerald-500/10 text-emerald-300" : "bg-white/[0.05] text-ink-400")}>
                      {task.enabled ? t("active") : t("paused")}
                    </span>
                    <span className="text-[9.5px] text-ink-400">
                      {locale === "fa" ? `هر ${task.everyMinutes} دقیقه` : `every ${task.everyMinutes}m`}
                    </span>
                    <span className="text-[9.5px] text-ink-400/70">· {task.model}</span>
                  </div>
                  <p className="mt-0.5 line-clamp-1 text-[11px] text-ink-400">{task.prompt}</p>
                </div>
                <div className="flex items-center gap-2 text-[9.5px] text-ink-400">
                  <span className="hidden sm:block">
                    {t("lastRun")}: {task.lastRun ? timeAgo(task.lastRun, locale) : t("never")}
                  </span>
                  {task.lastStatus && (
                    <span className={cn("size-1.5 rounded-full", task.lastStatus === "ok" ? "bg-emerald-400" : "bg-rose-400")} />
                  )}
                </div>
                <div className="flex items-center gap-1">
                  <button onClick={() => run(task)} disabled={running === task.id} className="btn !py-1 !text-[10.5px]">
                    {running === task.id ? <Loader2 className="size-3 animate-spin" /> : <Play className="size-3" />} {t("runNow")}
                  </button>
                  {task.lastResult && (
                    <button onClick={() => setExpanded(expanded === task.id ? null : task.id)} className="grid size-7 place-items-center rounded-lg text-ink-400 hover:bg-white/[0.06] hover:text-ink-100" aria-label={t("result")}>
                      <ChevronDown className={cn("size-3.5 transition-transform", expanded === task.id && "rotate-180")} />
                    </button>
                  )}
                  <button onClick={() => remove(task)} className="grid size-7 place-items-center rounded-lg text-ink-400 hover:bg-rose-500/10 hover:text-rose-300" aria-label={t("delete")}>
                    <Trash2 className="size-3.5" />
                  </button>
                </div>
              </div>
              {expanded === task.id && task.lastResult && (
                <div className="border-t border-white/[0.06] px-4 py-3">
                  <div className="mb-1.5 flex flex-wrap items-center gap-3 text-[9.5px] text-ink-400">
                    <span>{task.lastRun ? formatClock(task.lastRun, locale) : ""}</span>
                    <span>{task.runs} runs</span>
                    <span>{task.lastStatus}</span>
                    <span className="ms-auto">automations/*.md</span>
                  </div>
                  <pre className="scroll max-h-64 overflow-auto whitespace-pre-wrap rounded-lg bg-black/30 p-3 text-[11px] leading-relaxed text-ink-300">{task.lastResult}</pre>
                </div>
              )}
            </div>
          ))}
        </div>
      )}

      <div className="mt-5 rounded-xl border border-white/[0.06] bg-white/[0.01] px-3.5 py-3 text-[10.5px] leading-relaxed text-ink-400">
        <p className="mb-1 font-medium text-ink-300">{locale === "fa" ? "چطور ۲۴/۷ کار می‌کند" : "How 24/7 works"}</p>
        <p>
          {locale === "fa"
            ? "vercel.json یک Cron روی /api/cron ثبت می‌کند که هر ۱۵ دقیقه اجراهای سررسیده را انجام می‌دهد. برای امنیت، CRON_SECRET را در ورسل تنظیم کنید. خروجی در فضای کاری و در صورت اتصال تلگرام به چت شما ارسال می‌شود."
            : "A scheduler calls /api/cron with the CRON_SECRET bearer token every 15 minutes (Supabase pg_cron + pg_net, cron-job.org, or the included GitHub Actions workflow). vercel.json keeps a daily cron as a fallback on Hobby. Due runs write a markdown report and notify Telegram if a bot is connected."}
        </p>
      </div>

      {creating && (
        <div className="fixed inset-0 z-[70] grid place-items-center overflow-y-auto bg-black/60 p-4 backdrop-blur-sm" onClick={() => setCreating(false)}>
          <div className="my-8 w-full max-w-lg rounded-2xl border border-white/10 bg-[#0c0c14] p-5 fade-up" onClick={(e) => e.stopPropagation()}>
            <div className="mb-3 flex items-center justify-between">
              <h3 className="flex items-center gap-2 text-[14px] font-medium text-ink-100"><Timer className="size-4 text-violet-300" /> {t("newAutomation")}</h3>
              <button onClick={() => setCreating(false)} className="text-ink-400 hover:text-ink-100"><X className="size-4" /></button>
            </div>
            <div className="flex flex-col gap-2.5">
              <div>
                <label className="mb-1 block text-[10px] uppercase tracking-wide text-ink-400">{t("newAutomation")}</label>
                <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="Daily repo audit" className="input" />
              </div>
              <div>
                <label className="mb-1 block text-[10px] uppercase tracking-wide text-ink-400">Prompt</label>
                <textarea
                  value={form.prompt}
                  onChange={(e) => setForm({ ...form, prompt: e.target.value })}
                  rows={4}
                  placeholder={locale === "fa" ? "وضعیت آخرین دیپلوی‌های ورسل را بررسی کن و اگر خطا بود خلاصه بده…" : "Check the latest Vercel deployments, summarise failures and next actions…"}
                  className="textarea"
                />
              </div>
              <div className="grid grid-cols-2 gap-2.5">
                <div>
                  <label className="mb-1 block text-[10px] uppercase tracking-wide text-ink-400">{t("interval")}</label>
                  <select value={form.everyMinutes} onChange={(e) => setForm({ ...form, everyMinutes: Number(e.target.value) })} className="select">
                    <option value={15}>15 min</option>
                    <option value={60}>1 hour</option>
                    <option value={360}>6 hours</option>
                    <option value={1440}>24 hours</option>
                  </select>
                </div>
                <div>
                  <label className="mb-1 block text-[10px] uppercase tracking-wide text-ink-400">{t("model")}</label>
                  <select
                    value={`${form.providerId}::${form.model}`}
                    onChange={(e) => {
                      const [providerId, model] = e.target.value.split("::");
                      setForm({ ...form, providerId, model });
                    }}
                    className="select"
                  >
                    {providerOptions.map((opt) => (
                      <option key={`${opt.provider}-${opt.model}`} value={`${opt.provider}::${opt.model}`}>
                        {opt.name.split(" ")[0]} · {opt.model}
                      </option>
                    ))}
                  </select>
                </div>
              </div>
            </div>
            <div className="mt-4 flex justify-end gap-2">
              <button onClick={() => setCreating(false)} className="btn">{t("cancel")}</button>
              <button onClick={() => void create()} className="btn btn-primary">{t("create")}</button>
            </div>
          </div>
        </div>
      )}
    </PageShell>
  );
}

function Info({ icon: Icon, label, value, hint }: { icon: React.ElementType; label: string; value: string; hint: string }) {
  return (
    <div className="flex items-start gap-2.5 rounded-xl border border-white/[0.07] bg-white/[0.02] px-3.5 py-3">
      <span className="mt-0.5 grid size-7 place-items-center rounded-lg bg-violet-500/10 text-violet-300"><Icon className="size-3.5" /></span>
      <div>
        <p className="text-[9.5px] uppercase tracking-[0.12em] text-ink-400">{label}</p>
        <p className="text-[13px] font-medium text-ink-100">{value}</p>
        <p className="text-[9.5px] text-ink-400/70">{hint}</p>
      </div>
    </div>
  );
}
