"use client";

import { useMemo, useRef, useState } from "react";
import {
  AlertCircle,
  Brain,
  CheckCircle2,
  ChevronRight,
  Cpu,
  Database,
  Download,
  ExternalLink,
  Globe,
  HardDrive,
  Key,
  Languages,
  Loader2,
  Lock,
  RefreshCw,
  RotateCcw,
  Rocket,
  Save,
  Settings as SettingsIcon,
  ShieldCheck,
  Sparkles,
  Trash2,
  Upload,
  Volume2,
  Wand2,
  Zap,
} from "lucide-react";
import { useI18n } from "@/lib/i18n";
import { usePrefs, useThreads } from "@/lib/client/store";
import { useResource } from "@/lib/client/hooks";
import { api } from "@/lib/client/api";
import type { MemoryItem, ProviderInfo } from "@/lib/types";
import { PageHeader, PageShell } from "@/components/page-header";
import { useToast } from "@/components/toast";
import { cn, cxNumber, downloadBlob, formatNumber, timeAgo } from "@/lib/utils";

export default function SettingsPage() {
  const { t, locale, setLocale } = useI18n();
  const toast = useToast();
  const prefs = usePrefs();
  const { threads, clearAll, importThreads } = useThreads();
  const { data: providerData, refresh: refreshProviders } = useResource<{ providers: ProviderInfo[]; storage: string }>("/api/providers");
  const { data: memoryData, refresh: refreshMemories } = useResource<{ memories: MemoryItem[] }>("/api/memory");
  const { data: usage, refresh: refreshUsage } = useResource<{
    events: {
      at: number;
      providerId: string;
      model: string;
      promptTokens: number;
      completionTokens: number;
      savedTokens: number;
      keyId?: string;
      keyLabel?: string;
      kind?: "chat" | "image" | "video";
    }[];
    byKey?: {
      providerId: string;
      keyId: string;
      keyLabel?: string;
      requests: number;
      images: number;
      total: number;
      lastAt: number;
    }[];
    today: { requests: number; promptTokens: number; completionTokens: number; savedTokens: number; total: number };
    allTime: { requests: number; promptTokens: number; completionTokens: number; savedTokens: number };
  }>("/api/usage");
  const { data: health, refresh: refreshHealth } = useResource<{
    storage: string;
    providersReady: number;
    keys: Record<string, boolean>;
    cron: boolean;
    version: string;
  }>("/api/health");
  const importRef = useRef<HTMLInputElement>(null);
  const [memoryText, setMemoryText] = useState("");
  const [memoryBusy, setMemoryBusy] = useState(false);

  const providers = useMemo(() => providerData?.providers ?? [], [providerData]);

  const exportChats = () => {
    downloadBlob(`darli-ai-chats-${new Date().toISOString().slice(0, 10)}.json`, JSON.stringify({ version: 1, threads }, null, 2), "application/json");
    toast(t("exported") || "Exported", "success");
  };

  const importChats = async (file: File) => {
    try {
      const data = JSON.parse(await file.text());
      const list = Array.isArray(data) ? data : data.threads;
      if (!Array.isArray(list)) throw new Error("Invalid file");
      importThreads(list);
      toast(`${list.length} chats imported`, "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  return (
    <PageShell>
      <PageHeader
        icon={<SettingsIcon className="size-4" />}
        title={t("settings")}
        subtitle={locale === "fa" ? "ارائه‌دهنده‌ها، مدل‌ها، ظاهر، داده و استقرار — همه در یک جا." : "Providers, models, appearance, data and deployment — all in one place."}
        actions={
          <button
            onClick={() => {
              refreshProviders();
              refreshUsage();
              refreshHealth();
              refreshMemories();
            }}
            className="btn !py-1.5 !text-[11.5px]"
          >
            <RefreshCw className="size-3.5" /> {t("refresh")}
          </button>
        }
      />

      <Section icon={<Key className="size-4" />} title={locale === "fa" ? "ارائه‌دهنده‌های توکن" : "Token providers"} subtitle={locale === "fa" ? "کلید FreeModel و AnyModel را وارد کنید؛ درخواست‌ها سمت سرور به این دو مسیر می‌روند." : "Add your FreeModel and AnyModel keys. Requests are proxied server-side to these OpenAI-compatible endpoints."}>
        <div className="grid gap-3 md:grid-cols-2">
          {providers.map((provider) => (
            <ProviderCard
              key={provider.id}
              provider={provider}
              onChanged={async () => {
                await refreshProviders();
                await refreshHealth();
              }}
            />
          ))}
        </div>
        <div className="mt-3 flex items-start gap-2.5 rounded-xl border border-amber-500/15 bg-amber-500/[0.04] px-3 py-2.5 text-[10.5px] leading-relaxed text-amber-200/80">
          <Sparkles className="mt-0.5 size-3.5 shrink-0" />
          <p>
            {locale === "fa"
              ? "تا وقتی کلید ندارید، Demo Engine همه بخش‌ها را کار می‌اندازد. بعد از ذخیره کلید، «Sync models» فهرست واقعی مدل‌ها را از /v1/models می‌گیرد. کلیدها AES-256-GCM رمزنگاری و فقط سمت سرور استفاده می‌شوند."
              : "Until a key exists, the Demo Engine keeps every feature alive. After saving, Sync models pulls the live catalog from /v1/models. Keys are AES-256-GCM encrypted and used server-side only."}
          </p>
        </div>
      </Section>

      <Section icon={<Wand2 className="size-4" />} title={locale === "fa" ? "رفتار مدل" : "Model behaviour"} subtitle={locale === "fa" ? "پیش‌فرض‌های هر گفتگو — قابل تغییر از کامپوزر." : "Defaults for every new turn — still adjustable from the composer."}>
        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <div className="mb-1 flex items-center justify-between">
              <label className="text-[11px] text-ink-300">{t("temperature")}</label>
              <span className="font-mono text-[10.5px] text-ink-400">{prefs.temperature.toFixed(2)}</span>
            </div>
            <input
              type="range"
              min={0}
              max={1.5}
              step={0.05}
              value={prefs.temperature}
              onChange={(e) => prefs.set({ temperature: Number(e.target.value) })}
              className="w-full accent-violet-500"
            />
            <p className="mt-1 text-[9.5px] text-ink-400/70">
              {locale === "fa" ? "کم = دقیق و کدی؛ زیاد = خلاق" : "Low = precise/code, high = creative"}
            </p>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-ink-300">{t("maxTokens")}</label>
            <input
              type="number"
              min={256}
              max={32000}
              step={256}
              value={prefs.maxTokens}
              onChange={(e) => prefs.set({ maxTokens: Number(e.target.value) || 4096 })}
              className="input"
            />
            <p className="mt-1 text-[9.5px] text-ink-400/70">{locale === "fa" ? "سقف خروجی هر پاسخ" : "Per-response output ceiling"}</p>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-ink-300">
              {locale === "fa" ? "بودجهٔ زمینه (توکن)" : "Context budget (tokens)"}
            </label>
            <input
              type="number"
              min={0}
              max={200000}
              step={4000}
              value={prefs.contextBudget ?? 0}
              onChange={(e) => prefs.set({ contextBudget: Math.max(0, Number(e.target.value) || 0) })}
              className="input"
            />
            <p className="mt-1 text-[9.5px] text-ink-400/70">
              {locale === "fa"
                ? "۰ = خودکار (۸ هزار گفتگو / ۱۲ هزار ایجنت / ۲۴ هزار کد). تاریخچهٔ قدیمی‌تر خلاصه می‌شود."
                : "0 = automatic (8k chat / 12k agent / 24k code). Older history is compacted."}
            </p>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-ink-300">
              {locale === "fa" ? "سقف توکن هر پاسخ (همهٔ مراحل)" : "Per-reply token cap (all steps)"}
            </label>
            <input
              type="number"
              min={0}
              max={400000}
              step={10000}
              value={prefs.turnTokenBudget ?? 0}
              onChange={(e) => prefs.set({ turnTokenBudget: Math.max(0, Number(e.target.value) || 0) })}
              className="input"
            />
            <p className="mt-1 text-[9.5px] text-ink-400/70">
              {locale === "fa"
                ? "۰ = خودکار (۱۲ هزار گفتگو / ۴۰ هزار ایجنت / ۶۰ هزار کد). با عبور از سقف، حلقه متوقف می‌شود."
                : "0 = automatic (12k chat / 40k agent / 60k code). The loop stops at the cap."}
            </p>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-ink-300">
              {locale === "fa" ? "سیاست ابزار" : "Tool policy"}
            </label>
            <select
              value={prefs.toolPolicy ?? "auto"}
              onChange={(e) => prefs.set({ toolPolicy: e.target.value as "auto" | "always" | "off" })}
              className="input"
            >
              <option value="auto">{locale === "fa" ? "خودکار — فقط وقتی لازم است" : "Auto — only when needed"}</option>
              <option value="always">{locale === "fa" ? "همیشه روشن" : "Always on"}</option>
              <option value="off">{locale === "fa" ? "همیشه خاموش" : "Always off"}</option>
            </select>
            <p className="mt-1 text-[9.5px] text-ink-400/70">
              {locale === "fa"
                ? "در حالت خودکار، پیام ساده بدون ارسال طرح‌وارهٔ ابزارها و بدون حلقهٔ اضافی پاسخ می‌گیرد."
                : "Auto answers a simple message without tool schemas or an extra tool loop."}
            </p>
          </div>
          <div>
            <label className="mb-1 block text-[11px] text-ink-300">
              {locale === "fa" ? "سقف مصرف روزانه (توکن)" : "Daily token cap"}
            </label>
            <input
              type="number"
              min={0}
              max={20000000}
              step={100000}
              value={prefs.dailyTokenBudget ?? 1000000}
              onChange={(e) => prefs.set({ dailyTokenBudget: Math.max(0, Number(e.target.value) || 0) })}
              className="input"
            />
            <p className="mt-1 text-[9.5px] text-ink-400/70">
              {locale === "fa"
                ? "۰ = بدون محدودیت. با رسیدن به سقف، درخواست‌های جدید تا فردا رد می‌شوند."
                : "0 = unlimited. Once reached, new requests are refused until tomorrow."}
            </p>
          </div>
        </div>
        <div className="mt-3 space-y-1.5 rounded-xl border border-violet-500/15 bg-violet-500/[0.04] px-3 py-2.5 text-[10.5px] leading-relaxed text-violet-100/75">
          <p>
            {locale === "fa"
              ? "چرا مصرف بالا می‌رود؟ هر مرحلهٔ ابزار کل زمینه (دستور سیستم + تاریخچه) را دوباره می‌فرستد و دوباره حساب می‌شود. مهارت‌ها حالا تنبل‌اند: پیام ساده هیچ مهارتی تزریق نمی‌کند. مدل‌های تصویر هم بر اساس پیکسل خروجی صورتحساب می‌شوند؛ برخی درگاه‌ها برای یک رندر بزرگ حدود ۲۰۰ هزار توکن گزارش می‌کنند."
              : "Why usage is high: every tool step re-sends the whole context (system prompt + history) and is billed again. Skills are now lazy — a simple message injects none. Image models bill by output pixels, and some gateways report ~200k tokens for a large render."}
          </p>
          <p>
            {locale === "fa"
              ? "در حالت «خودکار»، پیام ساده بدون طرح‌وارهٔ ابزار و بدون حلقهٔ اضافی پاسخ می‌گیرد. سقف روزانه جلوی مصرف انفجاری را می‌گیرد."
              : "In Auto, a simple message is answered without tool schemas or an extra loop. The daily cap prevents runaway spend."}
          </p>
        </div>
        <div className="mt-3 flex flex-col gap-2">
          <Toggle
            icon={<Sparkles className="size-3.5" />}
            label={t("agentMode")}
            hint={locale === "fa" ? "ایجنت فعال باشد؛ پیام‌های ساده به‌صورت خودکار بدون ابزار پاسخ می‌گیرند" : "Agent available; simple messages automatically skip tools"}
            checked={prefs.agentMode}
            onChange={(v) => prefs.set({ agentMode: v })}
          />
          <Toggle
            icon={<Volume2 className="size-3.5" />}
            label={t("autoSpeak")}
            hint={locale === "fa" ? "پاسخ‌ها با Web Speech خوانده شوند" : "Read answers with the browser speech engine"}
            checked={prefs.autoSpeak}
            onChange={(v) => prefs.set({ autoSpeak: v })}
          />
          <Toggle
            icon={<Zap className="size-3.5" />}
            label={t("compactContext")}
            hint={locale === "fa" ? "هرس خروجی ابزارها و حذف نوبت‌های قدیمی هنگام پر شدن زمینه" : "Prune tool output and drop old turns when context fills"}
            checked={prefs.compact}
            onChange={(v) => prefs.set({ compact: v })}
          />
        </div>
        <div className="mt-3">
          <label className="mb-1 block text-[11px] text-ink-300">{t("systemPrompt")}</label>
          <textarea
            value={prefs.customSystem}
            onChange={(e) => prefs.set({ customSystem: e.target.value })}
            rows={3}
            placeholder={locale === "fa" ? "مثلاً: همیشه پاسخ‌ها را کوتاه و فنی بنویس و کد را کامل بده." : "e.g. Always answer technically, keep prose short and output complete code."}
            className="textarea !text-[11.5px]"
          />
          <p className="mt-1 text-[9.5px] text-ink-400/70">
            {locale === "fa" ? "به‌عنوان بخش «دستور کاربر» به سیستم‌پرامپت اضافه می‌شود." : "Appended as a user-instructions section to the system prompt."}
          </p>
        </div>
      </Section>

      <Section
        icon={<Brain className="size-4" />}
        title={locale === "fa" ? "حافظه بلندمدت" : "Long-term memory"}
        subtitle={
          locale === "fa"
            ? "چیزهایی که باید در همه گفتگوها یادش بماند. جمله‌هایی مثل «یادت باشه…» یا «اسم من…» خودکار ذخیره می‌شوند."
            : "Facts that persist across every chat. Lines like “remember…” or “my name is…” are captured automatically."
        }
      >
        <form
          onSubmit={async (e) => {
            e.preventDefault();
            const text = memoryText.trim();
            if (!text) return;
            setMemoryBusy(true);
            try {
              await api("/api/memory", { method: "POST", body: JSON.stringify({ text }) });
              setMemoryText("");
              await refreshMemories();
              toast(locale === "fa" ? "به حافظه اضافه شد" : "Added to memory", "success");
            } catch (err) {
              toast((err as Error).message, "error");
            } finally {
              setMemoryBusy(false);
            }
          }}
          className="flex gap-1.5"
        >
          <input
            value={memoryText}
            onChange={(e) => setMemoryText(e.target.value)}
            placeholder={locale === "fa" ? "مثلاً: همیشه کد را کامل و بدون کامنت اضافه بنویس" : "e.g. Always write complete code without filler comments"}
            className="input !py-1.5 !text-[11px]"
          />
          <button type="submit" disabled={memoryBusy || !memoryText.trim()} className="btn btn-primary shrink-0 !px-3 !py-1.5 !text-[10.5px]">
            {memoryBusy ? <Loader2 className="size-3 animate-spin" /> : <Save className="size-3" />}
            {locale === "fa" ? "ذخیره" : "Save"}
          </button>
        </form>
        <div className="mt-2 space-y-1">
          {(memoryData?.memories || []).map((m) => (
            <div key={m.id} className="flex items-start gap-2 rounded-lg border border-white/[0.06] bg-black/20 px-2.5 py-1.5">
              <Brain className="mt-0.5 size-3 shrink-0 text-violet-300/70" />
              <p className="min-w-0 flex-1 text-[10.5px] leading-relaxed text-ink-200">{m.text}</p>
              <span className="shrink-0 text-[8.5px] text-ink-500">{timeAgo(m.createdAt, locale)}</span>
              <button
                onClick={async () => {
                  try {
                    await api(`/api/memory?id=${encodeURIComponent(m.id)}`, { method: "DELETE" });
                    await refreshMemories();
                  } catch (err) {
                    toast((err as Error).message, "error");
                  }
                }}
                className="rounded p-0.5 text-ink-500 hover:bg-rose-500/10 hover:text-rose-300"
                title="Forget"
              >
                <Trash2 className="size-3" />
              </button>
            </div>
          ))}
          {!memoryData?.memories?.length && (
            <p className="rounded-lg border border-dashed border-white/[0.08] px-2.5 py-2 text-[10px] text-ink-400/70">
              {locale === "fa" ? "حافظه خالی است. اولین چیز مهم را اضافه کنید." : "Memory is empty. Add the first durable fact."}
            </p>
          )}
        </div>
        <p className="mt-1.5 text-[9px] text-ink-400/60">
          {locale === "fa"
            ? "۲۰ مورد آخر در هر درخواست به مدل داده می‌شود؛ حداکثر ۸۰ مورد نگهداری می‌شود."
            : "The newest 20 memories are injected into every request; up to 80 are kept."}
        </p>
      </Section>

      <Section icon={<Languages className="size-4" />} title={locale === "fa" ? "زبان و ظاهر" : "Language & appearance"} subtitle={locale === "fa" ? "رابط دو زبانه با پشتیبانی کامل RTL." : "Bilingual interface with full RTL support."}>
        <div className="flex flex-wrap items-center gap-2">
          {(["en", "fa"] as const).map((l) => (
            <button
              key={l}
              onClick={() => setLocale(l)}
              className={cn(
                "flex items-center gap-2 rounded-xl border px-3 py-2 text-[12px] transition-colors",
                locale === l ? "border-violet-400/40 bg-violet-500/10 text-violet-200" : "border-white/[0.08] text-ink-300 hover:bg-white/[0.04]"
              )}
            >
              <Globe className="size-3.5" /> {l === "en" ? "English (LTR)" : "فارسی (RTL)"}
              {locale === l && <CheckCircle2 className="size-3.5" />}
            </button>
          ))}
          <div className="ms-auto flex items-center gap-2 text-[10px] text-ink-400">
            <span className="size-3 rounded-full bg-[#8b5cf6]" />
            <span className="size-3 rounded-full bg-[#22d3ee]" />
            <span className="size-3 rounded-full bg-[#fb7185]" />
            <span>Violet / Cyan / Rose</span>
          </div>
        </div>
        <div className="mt-3 flex flex-wrap gap-2">
          <button onClick={() => prefs.set({ sidebarCollapsed: !prefs.sidebarCollapsed })} className="btn !text-[11px]">
            {prefs.sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
          </button>
          <button onClick={() => prefs.set({ artifactOpen: !prefs.artifactOpen })} className="btn !text-[11px]">
            {prefs.artifactOpen ? "Hide artifact panel" : "Show artifact panel"}
          </button>
        </div>
      </Section>

      <Section icon={<Database className="size-4" />} title={locale === "fa" ? "داده و استفاده" : "Data & usage"} subtitle={locale === "fa" ? "گفتگوها در مرورگر شما می‌مانند؛ فایل‌ها سمت سرور." : "Chats live in your browser; workspace files live server-side."}>
        <div className="grid gap-2.5 sm:grid-cols-4">
          <Stat label={locale === "fa" ? "درخواست امروز" : "Requests today"} value={String(usage?.today.requests || 0)} />
          <Stat label={locale === "fa" ? "توکن امروز" : "Tokens today"} value={formatNumber(usage?.today.total || 0)} />
          <Stat label={locale === "fa" ? "صرفه‌جویی" : "Saved"} value={formatNumber(usage?.today.savedTokens || 0)} />
          <Stat label={locale === "fa" ? "گفتگوها" : "Chats"} value={String(threads.length)} />
        </div>
        {!!usage?.byKey?.length && (
          <div className="mt-3 overflow-hidden rounded-xl border border-white/[0.06]">
            <table className="w-full text-[10.5px]">
              <thead className="bg-white/[0.02] text-ink-400">
                <tr>
                  <th className="px-3 py-1.5 text-start font-medium">{locale === "fa" ? "کلید" : "key"}</th>
                  <th className="px-3 py-1.5 text-end font-medium">{locale === "fa" ? "درخواست" : "requests"}</th>
                  <th className="px-3 py-1.5 text-end font-medium">{locale === "fa" ? "تصویر" : "images"}</th>
                  <th className="px-3 py-1.5 text-end font-medium">tokens</th>
                  <th className="px-3 py-1.5 text-end font-medium">{locale === "fa" ? "آخرین" : "last"}</th>
                </tr>
              </thead>
              <tbody>
                {usage.byKey.slice(0, 8).map((k) => (
                  <tr key={`${k.providerId}:${k.keyId}`} className="border-t border-white/[0.04] text-ink-300">
                    <td className="px-3 py-1.5">
                      <span className="text-ink-200">{k.keyLabel || k.keyId}</span>
                      <span className="ms-1.5 text-[9px] text-ink-500">{k.providerId}</span>
                    </td>
                    <td className="px-3 py-1.5 text-end tabular-nums">{k.requests}</td>
                    <td className="px-3 py-1.5 text-end tabular-nums">{k.images || 0}</td>
                    <td className="px-3 py-1.5 text-end tabular-nums">{formatNumber(k.total)}</td>
                    <td className="px-3 py-1.5 text-end text-ink-400">{timeAgo(k.lastAt, locale)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="mt-3 flex flex-wrap gap-2">
          <button onClick={exportChats} className="btn !text-[11px]"><Download className="size-3.5" /> {t("exportData")}</button>
          <button onClick={() => importRef.current?.click()} className="btn !text-[11px]"><Upload className="size-3.5" /> {t("import")}</button>
          <input
            ref={importRef}
            type="file"
            accept="application/json"
            hidden
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) void importChats(file);
              e.target.value = "";
            }}
          />
          <button
            onClick={() => {
              if (window.confirm(t("confirm"))) {
                clearAll();
                toast(t("deleted"), "success");
              }
            }}
            className="btn !text-[11px] !text-rose-300 hover:!bg-rose-500/10"
          >
            <Trash2 className="size-3.5" /> {t("clearChats")}
          </button>
        </div>
        {!!usage?.events.length && (
          <div className="mt-3 overflow-hidden rounded-xl border border-white/[0.06]">
            <table className="w-full text-[10.5px]">
              <thead className="bg-white/[0.02] text-ink-400">
                <tr>
                  <th className="px-3 py-1.5 text-start font-medium">{t("provider")}</th>
                  <th className="px-3 py-1.5 text-start font-medium">{t("model")}</th>
                  <th className="px-3 py-1.5 text-end font-medium">prompt</th>
                  <th className="px-3 py-1.5 text-end font-medium">completion</th>
                  <th className="px-3 py-1.5 text-end font-medium">{locale === "fa" ? "زمان" : "when"}</th>
                </tr>
              </thead>
              <tbody>
                {usage.events.slice(0, 8).map((e, i) => (
                  <tr key={i} className="border-t border-white/[0.04] text-ink-300">
                    <td className="px-3 py-1.5">{e.providerId}</td>
                    <td className="max-w-[160px] truncate px-3 py-1.5 font-mono text-[10px]">
                      {e.model}
                      {e.keyLabel && <span className="ms-1 text-ink-500">· {e.keyLabel}</span>}
                    </td>
                    <td className="px-3 py-1.5 text-end tabular-nums">{cxNumber(e.promptTokens)}</td>
                    <td className="px-3 py-1.5 text-end tabular-nums">{cxNumber(e.completionTokens)}</td>
                    <td className="px-3 py-1.5 text-end text-ink-400">{timeAgo(e.at, locale)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Section>

      <Section icon={<Rocket className="size-4" />} title={locale === "fa" ? "استقرار و زیرساخت" : "Deployment & runtime"} subtitle={locale === "fa" ? "روی ورسل بالا بیاورید؛ برای ماندگاری داده Supabase وصل کنید." : "Ship it on Vercel; attach Supabase for durable storage."}>
        <div className="grid gap-2.5 sm:grid-cols-3">
          <RuntimeCard icon={<HardDrive className="size-3.5" />} label={t("storage")} value={health?.storage === "supabase" ? t("durable") : t("ephemeral")} good={health?.storage === "supabase"} />
          <RuntimeCard icon={<Cpu className="size-3.5" />} label={t("providerStatus")} value={`${health?.providersReady ?? 0} ${t("ready")}`} good={(health?.providersReady ?? 0) > 0} />
          <RuntimeCard icon={<ShieldCheck className="size-3.5" />} label={t("keys")} value={`${Object.values(health?.keys || {}).filter(Boolean).length} set`} good={Boolean(health?.keys?.secret)} />
        </div>
        <div className="mt-3 grid gap-2 sm:grid-cols-2">
          <a href="https://vercel.com/new/clone?repository-url=https://github.com/AlefLucifer/grokdesk" target="_blank" rel="noreferrer" className="btn justify-center !py-2 !text-[11.5px]">
            <Rocket className="size-3.5" /> {t("deployVercel")} <ExternalLink className="size-3" />
          </a>
          <a href="https://github.com/AlefLucifer/grokdesk#readme" target="_blank" rel="noreferrer" className="btn justify-center !py-2 !text-[11.5px]">
            <ChevronRight className="size-3.5" /> {t("docs")}
          </a>
        </div>
        <div className="mt-3 rounded-xl border border-white/[0.06] bg-black/30 p-3">
          <p className="mb-1.5 flex items-center gap-1.5 text-[10px] uppercase tracking-wide text-ink-400"><Lock className="size-3" /> Environment</p>
          <pre className="scroll overflow-x-auto text-[10px] leading-relaxed text-ink-300">
{`FREEMODEL_API_KEY=...
ANYMODEL_API_KEY=...
APP_SECRET=${"<openssl rand -hex 32>"}
CRON_SECRET=...
# optional durable storage
SUPABASE_URL=https://xxx.supabase.co
SUPABASE_SERVICE_ROLE_KEY=...`}
          </pre>
        </div>
        <div className="mt-2 flex items-center gap-2 text-[9.5px] text-ink-400/70">
          <span className={cn("size-1.5 rounded-full", health?.cron ? "bg-emerald-400" : "bg-amber-400")} />
          {health?.cron ? "Cron endpoint secured with CRON_SECRET" : "CRON_SECRET not set — add it before exposing /api/cron"}
          <span className="ms-auto">v{health?.version || "1.0.0"}</span>
        </div>
      </Section>

      {(usage?.events?.length ?? 0) > 0 && (
        <div className="pb-4 text-center text-[9.5px] text-ink-400/50">
          <Globe className="mx-auto mb-1 size-3" />
          {t("poweredBy")}
        </div>
      )}
    </PageShell>
  );
}

function ProviderCard({ provider, onChanged }: { provider: ProviderInfo; onChanged: () => Promise<void> }) {
  const { t, locale } = useI18n();
  const toast = useToast();
  const [apiKey, setApiKey] = useState("");
  const [keyLabel, setKeyLabel] = useState("");
  const [keyLimit, setKeyLimit] = useState("");
  const [baseUrl, setBaseUrl] = useState(provider.baseUrl);
  const [busy, setBusy] = useState<"save" | "sync" | "key" | null>(null);
  const [error, setError] = useState<string | null>(provider.lastError || null);
  const keys = provider.keys || [];
  const activeKey = keys.find((k) => k.active);

  const sync = async (mode: "save" | "sync") => {
    setBusy(mode);
    setError(null);
    try {
      if (mode === "save" && apiKey.trim()) {
        const limit = Number(keyLimit);
        await api("/api/providers", {
          method: "POST",
          body: JSON.stringify({
            action: "key_add",
            id: provider.id,
            apiKey: apiKey.trim(),
            label: keyLabel.trim() || undefined,
            limitTokens: Number.isFinite(limit) && limit > 0 ? Math.floor(limit) : undefined,
          }),
        });
        setApiKey("");
        setKeyLabel("");
        setKeyLimit("");
      }
      const result = await api<{
        message: string;
        providers: ProviderInfo[];
        models?: { id: string; tools?: boolean }[];
      }>("/api/providers", {
        method: "POST",
        body: JSON.stringify({ action: "test", id: provider.id, baseUrl }),
      });
      const models = result.models || [];
      // first real connection: move off the demo engine so the next message uses it
      if (models.length && usePrefs.getState().providerId === "demo") {
        const model = models.find((m) => m.tools) || models[0];
        usePrefs.getState().set({ providerId: provider.id, model: model.id });
        toast(`${result.message} · now using ${provider.name}`, "success");
      } else {
        toast(result.message, "success");
      }
      await onChanged();
    } catch (err) {
      const message = (err as Error).message;
      setError(message);
      toast(message, "error");
    } finally {
      setBusy(null);
    }
  };

  const keyAction = async (action: "key_remove" | "key_activate" | "key_reset", keyId: string) => {
    setBusy("key");
    try {
      const result = await api<{ message: string }>("/api/providers", {
        method: "POST",
        body: JSON.stringify({ action, id: provider.id, keyId }),
      });
      toast(result.message, "success");
      await onChanged();
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setBusy(null);
    }
  };

  const saveLimit = async (keyId: string, raw: string) => {
    const value = Number(raw);
    try {
      await api("/api/providers", {
        method: "POST",
        body: JSON.stringify({
          action: "key_limit",
          id: provider.id,
          keyId,
          limitTokens: Number.isFinite(value) && value > 0 ? Math.floor(value) : null,
        }),
      });
      toast(locale === "fa" ? "سقف توکن ذخیره شد" : "Token limit saved", "success");
      await onChanged();
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const toggle = async () => {
    try {
      await api("/api/providers", { method: "POST", body: JSON.stringify({ action: "toggle", id: provider.id, enabled: !provider.enabled }) });
      await onChanged();
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const usableKeys = keys.filter((k) => k.enabled && !k.cooldownUntil && k.remainingTokens !== 0).length;
  const ready = provider.hasKey && provider.enabled && (!keys.length || usableKeys > 0);

  return (
    <div className="rounded-xl border border-white/[0.07] bg-white/[0.015] p-3.5">
      <div className="flex items-start justify-between gap-2">
        <div className="flex items-center gap-2">
          <span className={cn("grid size-8 place-items-center rounded-lg", ready ? "bg-emerald-500/10 text-emerald-300" : "bg-white/[0.05] text-ink-400")}>
            <Zap className="size-4" />
          </span>
          <div>
            <h3 className="text-[12.5px] font-medium text-ink-100">{provider.name}</h3>
            <p className="text-[9.5px] text-ink-400">{provider.note}</p>
          </div>
        </div>
        <div className="flex items-center gap-1.5">
          <span className={cn("rounded-full px-1.5 py-0.5 text-[9px]", ready ? "bg-emerald-500/10 text-emerald-300" : "bg-amber-500/10 text-amber-300")}>
            {ready
              ? `${keys.length || 1} ${keys.length === 1 ? "key" : "keys"}`
              : keys.length
                ? locale === "fa" ? "همه تمام شد" : "all exhausted"
                : t("needsKey")}
          </span>
          <button onClick={toggle} className={cn("relative h-4 w-7 rounded-full p-0.5 transition-colors", provider.enabled ? "bg-violet-500/70" : "bg-white/10")} aria-label="Toggle provider">
            <span className={cn("block size-3 rounded-full bg-white transition-transform", provider.enabled && "translate-x-3 rtl:-translate-x-3")} />
          </button>
        </div>
      </div>

      <div className="mt-3 space-y-1.5">
        {keys.map((key) => {
          const exhausted =
            (key.limitTokens !== undefined && key.usedTokens >= key.limitTokens) ||
            key.remainingTokens === 0 ||
            Boolean(key.cooldownUntil);
          return (
            <div
              key={key.id}
              className={cn(
                "rounded-lg border px-2 py-1.5",
                key.active ? "border-violet-400/30 bg-violet-500/[0.06]" : "border-white/[0.06] bg-black/20",
                exhausted && "border-amber-400/25"
              )}
            >
              <div className="flex items-center gap-1.5">
                <span className={cn("size-1.5 rounded-full", key.active ? "bg-violet-300" : exhausted ? "bg-amber-300" : "bg-emerald-400/70")} />
                <span className="truncate text-[10.5px] text-ink-200">{key.label}</span>
                <span className="font-mono text-[9px] text-ink-400">{key.masked}</span>
                {key.active && (
                  <span className="rounded bg-violet-500/15 px-1 py-0.5 text-[8px] uppercase tracking-wide text-violet-200">
                    {locale === "fa" ? "فعال" : "active"}
                  </span>
                )}
                {exhausted && (
                  <span className="rounded bg-amber-500/10 px-1 py-0.5 text-[8px] text-amber-200">
                    {key.cooldownUntil ? (locale === "fa" ? "استراحت" : "cooldown") : locale === "fa" ? "تمام شد" : "exhausted"}
                  </span>
                )}
                <div className="ms-auto flex items-center gap-0.5">
                  {!key.active && (
                    <button
                      onClick={() => void keyAction("key_activate", key.id)}
                      disabled={busy !== null}
                      className="rounded px-1.5 py-0.5 text-[9px] text-ink-300 hover:bg-white/[0.06] hover:text-ink-100"
                    >
                      {locale === "fa" ? "استفاده" : "Use"}
                    </button>
                  )}
                  {key.source === "stored" && (
                    <button
                      onClick={() => void keyAction("key_reset", key.id)}
                      disabled={busy !== null}
                      className="rounded p-0.5 text-ink-500 hover:bg-white/[0.06] hover:text-ink-200"
                      title="Reset used-token counter"
                    >
                      <RotateCcw className="size-3" />
                    </button>
                  )}
                  {key.source === "stored" && (
                    <button
                      onClick={() => void keyAction("key_remove", key.id)}
                      disabled={busy !== null}
                      className="rounded p-0.5 text-ink-500 hover:bg-rose-500/10 hover:text-rose-300"
                      title="Remove key"
                    >
                      <Trash2 className="size-3" />
                    </button>
                  )}
                </div>
              </div>
              <div className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-0.5 text-[9px] text-ink-400">
                <span>
                  {locale === "fa" ? "مصرف" : "used"} <b className="font-medium text-ink-200">{formatNumber(key.usedTokens)}</b> tok
                </span>
                {key.remainingTokens !== undefined ? (
                  <span>
                    · {locale === "fa" ? "باقی" : "left"} <b className="font-medium text-emerald-300/90">{formatNumber(key.remainingTokens)}</b> tok
                  </span>
                ) : (
                  <span className="text-ink-500">
                    · {locale === "fa" ? "باقی‌مانده نامشخص — سقف بگذارید" : "remaining unknown — set a cap"}
                  </span>
                )}
                {!!key.limitTokens && (
                  <span>· {locale === "fa" ? "سقف" : "cap"} {formatNumber(key.limitTokens)}</span>
                )}
                <span>· {key.requests} req</span>
                {!!key.images && <span>· {key.images} img</span>}
                {key.source === "stored" && (
                  <label className="ms-auto flex items-center gap-1 text-[8.5px]">
                    {locale === "fa" ? "سقف" : "cap"}
                    <input
                      type="number"
                      min={0}
                      defaultValue={key.limitTokens || ""}
                      placeholder="∞"
                      onBlur={(e) => void saveLimit(key.id, e.target.value)}
                      onKeyDown={(e) => {
                        if (e.key === "Enter") (e.target as HTMLInputElement).blur();
                      }}
                      className="w-16 rounded border border-white/[0.08] bg-black/30 px-1 py-0.5 font-mono text-[8.5px] text-ink-200"
                    />
                  </label>
                )}
              </div>
              {key.lastError && <p className="mt-1 truncate text-[8.5px] text-amber-200/70" title={key.lastError}>{key.lastError}</p>}
            </div>
          );
        })}
        {!keys.length && <p className="text-[9.5px] text-ink-400/70">{locale === "fa" ? "هنوز کلیدی ذخیره نشده." : "No key saved yet."}</p>}
      </div>

      <div className="mt-2.5 flex flex-col gap-2">
        <div>
          <label className="mb-1 block text-[9.5px] uppercase tracking-wide text-ink-400">
            {keys.length ? (locale === "fa" ? "افزودن کلید بعدی" : "Add another key") : t("apiKey")}
          </label>
          <input
            type="password"
            value={apiKey}
            onChange={(e) => setApiKey(e.target.value)}
            placeholder="sk-… / token"
            className="input font-mono !py-1.5 !text-[11px]"
            autoComplete="off"
          />
        </div>
        <div className="grid grid-cols-[1fr_88px] gap-1.5">
          <input
            value={keyLabel}
            onChange={(e) => setKeyLabel(e.target.value)}
            placeholder={locale === "fa" ? "برچسب (مثلاً کلید ۲)" : "label (e.g. Key 2)"}
            className="input !py-1.5 !text-[10.5px]"
          />
          <input
            type="number"
            min={0}
            value={keyLimit}
            onChange={(e) => setKeyLimit(e.target.value)}
            placeholder={locale === "fa" ? "سقف توکن" : "token cap"}
            className="input font-mono !py-1.5 !text-[10px]"
          />
        </div>
        <div>
          <label className="mb-1 block text-[9.5px] uppercase tracking-wide text-ink-400">{t("baseUrl")}</label>
          <input value={baseUrl} onChange={(e) => setBaseUrl(e.target.value)} className="input font-mono !py-1.5 !text-[11px]" spellCheck={false} />
        </div>
      </div>

      <div className="mt-2.5 flex items-center gap-1.5">
        <button onClick={() => void sync("save")} disabled={busy !== null} className="btn btn-primary flex-1 justify-center !py-1.5 !text-[10.5px]">
          {busy ? <Loader2 className="size-3 animate-spin" /> : <Save className="size-3" />}
          {apiKey.trim() ? (locale === "fa" ? "افزودن و سینک" : "Add key & sync") : locale === "fa" ? "سینک مدل‌ها" : "Sync models"}
        </button>
        <button onClick={() => void sync("sync")} disabled={busy !== null || !provider.hasKey} className="btn !py-1.5 !text-[10.5px]" title={t("syncModels")}>
          <RefreshCw className={cn("size-3", busy === "sync" && "animate-spin")} />
        </button>
      </div>

      <p className="mt-1.5 text-[8.5px] leading-relaxed text-ink-400/70">
        {locale === "fa"
          ? `چرخش خودکار: کلید فعال ${activeKey?.label || "—"}؛ روی ۴۰۱/۴۰۲/۴۲۹ یا رسیدن به سقف، کلید بعدی خودکار فعال می‌شود.`
          : `Auto-failover: active ${activeKey?.label || "—"}; on 401/402/429 or a reached cap the next key takes over.`}
      </p>

      {error && (
        <div className="mt-2 flex items-start gap-1.5 rounded-lg border border-rose-500/20 bg-rose-500/[0.05] px-2 py-1.5 text-[9.5px] leading-relaxed text-rose-200/90">
          <AlertCircle className="mt-0.5 size-3 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      <div className="mt-2.5">
        <p className="mb-1 flex items-center justify-between text-[9.5px] text-ink-400">
          <span>{t("models")}</span>
          <span>{provider.models.length}{provider.modelsSyncedAt ? ` · ${timeAgo(provider.modelsSyncedAt, locale)}` : ""}</span>
        </p>
        <div className="flex flex-wrap gap-1">
          {provider.models.slice(0, 6).map((m) => (
            <span key={m.id} className="chip !py-0.5 font-mono !text-[8.5px]">{m.id}</span>
          ))}
          {provider.models.length > 6 && <span className="chip !py-0.5 !text-[8.5px]">+{provider.models.length - 6}</span>}
        </div>
      </div>
    </div>
  );
}

function Section({ icon, title, subtitle, children }: { icon: React.ReactNode; title: string; subtitle: string; children: React.ReactNode }) {
  return (
    <section className="mb-7">
      <div className="mb-3 flex items-start gap-2.5">
        <span className="mt-0.5 grid size-7 place-items-center rounded-lg border border-white/[0.07] bg-white/[0.03] text-violet-200">{icon}</span>
        <div>
          <h2 className="text-[13.5px] font-medium text-ink-100">{title}</h2>
          <p className="mt-0.5 max-w-[80ch] text-[10.5px] leading-relaxed text-ink-400">{subtitle}</p>
        </div>
      </div>
      {children}
    </section>
  );
}

function Toggle({ icon, label, hint, checked, onChange }: { icon: React.ReactNode; label: string; hint: string; checked: boolean; onChange: (v: boolean) => void }) {
  return (
    <div className="flex items-center gap-2.5 rounded-xl border border-white/[0.06] bg-white/[0.015] px-3 py-2">
      <span className="text-ink-400">{icon}</span>
      <div className="min-w-0 flex-1">
        <p className="text-[11.5px] text-ink-200">{label}</p>
        <p className="text-[9.5px] text-ink-400/70">{hint}</p>
      </div>
      <button onClick={() => onChange(!checked)} className={cn("relative h-[18px] w-8 shrink-0 rounded-full p-0.5 transition-colors", checked ? "bg-violet-500/80" : "bg-white/10")} aria-pressed={checked}>
        <span className={cn("block size-3.5 rounded-full bg-white shadow transition-transform", checked && "translate-x-3.5 rtl:-translate-x-3.5")} />
      </button>
    </div>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-xl border border-white/[0.06] bg-white/[0.02] px-3 py-2.5">
      <p className="text-[9px] uppercase tracking-[0.1em] text-ink-400">{label}</p>
      <p className="mt-0.5 text-[16px] font-semibold text-ink-100">{value}</p>
    </div>
  );
}

function RuntimeCard({ icon, label, value, good }: { icon: React.ReactNode; label: string; value: string; good: boolean }) {
  return (
    <div className="flex items-center gap-2.5 rounded-xl border border-white/[0.06] bg-white/[0.02] px-3 py-2.5">
      <span className={cn("grid size-7 place-items-center rounded-lg", good ? "bg-emerald-500/10 text-emerald-300" : "bg-amber-500/10 text-amber-300")}>{icon}</span>
      <div>
        <p className="text-[9px] uppercase tracking-[0.1em] text-ink-400">{label}</p>
        <p className="text-[11.5px] text-ink-100">{value}</p>
      </div>
    </div>
  );
}
