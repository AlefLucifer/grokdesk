"use client";

import { useEffect, useMemo, useState } from "react";
import {
  Download,
  ExternalLink,
  Loader2,
  Plus,
  Search,
  Sparkles,
  Star,
  Trash2,
  WandSparkles,
  X,
} from "lucide-react";
import { useResource } from "@/lib/client/hooks";
import { useI18n } from "@/lib/i18n";
import type { Skill } from "@/lib/types";
import { api } from "@/lib/client/api";
import { PageHeader, PageShell } from "@/components/page-header";
import { GitHubIcon } from "@/components/brand";
import { useToast } from "@/components/toast";
import { cn, formatNumber } from "@/lib/utils";

interface Injection {
  budget: number;
  usedTokens: number;
  included: string[];
  skipped: string[];
  pinned?: string[];
  reasons?: Record<string, string>;
  enabled?: number;
}

interface Discovered {
  fullName: string;
  description: string;
  stars: number | null;
  url: string;
  owner: string;
}

export default function SkillsPage() {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { data, refresh, loading } = useResource<{
    skills: Skill[];
    injection?: Injection;
  }>("/api/skills");
  const [tab, setTab] = useState<"installed" | "discover">("installed");
  const [query, setQuery] = useState("");
  const [preview, setPreview] = useState<Injection | null>(null);
  const [category, setCategory] = useState("all");
  const [installOpen, setInstallOpen] = useState(false);
  const [repo, setRepo] = useState("");
  const [installing, setInstalling] = useState(false);
  const [packBusy, setPackBusy] = useState(false);
  const [discoverQuery, setDiscoverQuery] = useState("agent skills SKILL.md");
  const [discovering, setDiscovering] = useState(false);
  const [repos, setRepos] = useState<Discovered[]>([]);
  const [discoverNote, setDiscoverNote] = useState("");

  const skills = data?.skills ?? [];
  const categories = useMemo(() => [...new Set(skills.map((s) => s.category))], [skills]);
  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return skills.filter(
      (s) =>
        (category === "all" || s.category === category) &&
        (!q || s.name.toLowerCase().includes(q) || s.description.toLowerCase().includes(q) || s.tags.join(" ").toLowerCase().includes(q))
    );
  }, [skills, query, category]);

  const enabled = skills.filter((s) => s.enabled);
  const injection = preview ?? data?.injection;

  // Typing in the search box doubles as a live preview of what the lazy router
  // would inject for that message — the same endpoint chat uses.
  useEffect(() => {
    const q = query.trim();
    if (!q) {
      setPreview(null);
      return;
    }
    let cancelled = false;
    const timer = setTimeout(() => {
      api<{ injection: Injection }>(`/api/skills?q=${encodeURIComponent(q)}`)
        .then((res) => {
          if (!cancelled) setPreview(res.injection);
        })
        .catch(() => {});
    }, 350);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [query]);
  const injected = useMemo(() => new Set(injection?.included || []), [injection]);
  const skipped = useMemo(() => new Set(injection?.skipped || []), [injection]);

  const pin = async (skill: Skill) => {
    try {
      await api("/api/skills", {
        method: "POST",
        body: JSON.stringify({ action: "pin", id: skill.id, pinned: !skill.pinned }),
      });
      await refresh();
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const toggle = async (skill: Skill) => {
    try {
      await api("/api/skills", {
        method: "POST",
        body: JSON.stringify({ action: "toggle", id: skill.id, enabled: !skill.enabled }),
      });
      await refresh();
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const remove = async (skill: Skill) => {
    try {
      await api("/api/skills", { method: "POST", body: JSON.stringify({ action: "remove", id: skill.id }) });
      await refresh();
      toast(t("deleted"), "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const installFromGithub = async (value?: string) => {
    const input = (value ?? repo).trim();
    if (!input) return;
    setInstalling(true);
    try {
      const result = await api<{ message?: string; note?: string; installed?: string[] }>("/api/skills", {
        method: "POST",
        body: JSON.stringify({ action: "install-github", repo: input }),
      });
      await refresh();
      toast(result.message || t("skillInstalled"), "success");
      if (result.note) toast(result.note, "info");
      setInstallOpen(false);
      setRepo("");
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setInstalling(false);
    }
  };

  const installStarter = async () => {
    setPackBusy(true);
    try {
      const result = await api<{ message: string; installed: string[]; failed: string[] }>("/api/skills", {
        method: "POST",
        body: JSON.stringify({ action: "install-starter" }),
      });
      await refresh();
      toast(result.message, "success");
      if (result.failed?.length) toast(`${result.failed.length} repo(s) skipped — check GitHub limits`, "info");
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setPackBusy(false);
    }
  };

  const discover = async () => {
    setDiscovering(true);
    setDiscoverNote("");
    try {
      const result = await api<{ repos: Discovered[]; source: string; note?: string }>(
        `/api/skills/discover?q=${encodeURIComponent(discoverQuery)}`
      );
      setRepos(result.repos);
      if (result.note) setDiscoverNote(result.note);
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setDiscovering(false);
    }
  };

  return (
    <PageShell wide>
      <PageHeader
        icon={<WandSparkles className="size-4" />}
        title={t("skillsTitle")}
        subtitle={t("skillsSub")}
        actions={
          <>
            <button onClick={() => void installStarter()} disabled={packBusy} className="btn !py-1.5 !text-[11.5px]">
              {packBusy ? <Loader2 className="size-3.5 animate-spin" /> : <Sparkles className="size-3.5" />}
              {locale === "fa" ? "پک شروع" : "Starter pack"}
            </button>
            <button onClick={() => setInstallOpen(true)} className="btn btn-primary !py-1.5 !text-[11.5px]">
              <GitHubIcon className="size-3.5" /> {t("installFromGithub")}
            </button>
          </>
        }
      />

      <div className="mb-5 grid gap-2.5 sm:grid-cols-3">
        <Stat label={t("skillsInstalled")} value={String(skills.length)} hint={`${enabled.length} ${locale === "fa" ? "قابل انتخاب" : "available"}`} />
        <Stat
          label={locale === "fa" ? "تزریق در پیام فعلی" : "Injected now"}
          value={formatNumber(injection?.usedTokens ?? 0)}
          hint={
            locale === "fa"
              ? `از بودجهٔ ${formatNumber(injection?.budget || 2500)} · فقط مهارت مرتبط یا پین‌شده`
              : `of ${formatNumber(injection?.budget || 2500)} · only matched or pinned`
          }
        />
        <Stat label={locale === "fa" ? "دسته‌بندی‌ها" : "Categories"} value={String(categories.length)} hint={locale === "fa" ? "طراحی، مهندسی، رسانه…" : "design, engineering, media…"} />
      </div>

      <div className="mb-4 flex items-start gap-2.5 rounded-xl border border-emerald-500/15 bg-emerald-500/[0.04] px-3 py-2.5 text-[10.5px] leading-relaxed text-emerald-100/75">
        <Sparkles className="mt-0.5 size-3.5 shrink-0" />
        <p>
          {locale === "fa"
            ? "مهارت‌ها تنبل (lazy) هستند: برای یک پیام ساده هیچ مهارتی وارد پرامپت نمی‌شود. فقط وقتی متن پیام با تگ/نام/ریپوی مهارت بخواند، یا خودت آن را با ستاره پین کنی، فعال می‌شود. حداکثر ۲ مهارت و ۲٬۵۰۰ توکن در هر درخواست."
            : "Skills are lazy: a simple message injects nothing. A skill activates only when the message matches its tags/name/repo, or when you pin it with the star. Max 2 skills / 2,500 tokens per request."}
        </p>
      </div>

      {!!injection?.skipped.length && (
        <div className="mb-4 rounded-xl border border-amber-500/20 bg-amber-500/[0.05] px-3 py-2 text-[10.5px] leading-relaxed text-amber-200/80">
          {locale === "fa"
            ? `${injection.skipped.length} مهارتِ انتخاب‌شده در بودجهٔ ۲٬۵۰۰ توکنی جا نشد. اولویت با پین‌شده‌ها و ریپوهای نصب‌شده است؛ چند مهارت را unpin کنید یا متنشان را کوتاه‌تر کنید.`
            : `${injection.skipped.length} selected skill(s) do not fit the 2,500-token budget. Pinned and imported skills are prioritised; unpin a few or shorten their instructions.`}
        </div>
      )}

      <div className="mb-4 flex flex-wrap items-center gap-2">
        <div className="flex w-fit rounded-xl border border-white/[0.08] bg-white/[0.02] p-1">
          <button
            onClick={() => setTab("installed")}
            className={cn("rounded-lg px-3 py-1.5 text-[12px] transition-colors", tab === "installed" ? "bg-white/[0.08] text-ink-100" : "text-ink-400 hover:text-ink-200")}
          >
            {t("skillsInstalled")}
          </button>
          <button
            onClick={() => {
              setTab("discover");
              if (!repos.length) void discover();
            }}
            className={cn("rounded-lg px-3 py-1.5 text-[12px] transition-colors", tab === "discover" ? "bg-white/[0.08] text-ink-100" : "text-ink-400 hover:text-ink-200")}
          >
            {t("skillsDiscover")}
          </button>
        </div>
        {tab === "installed" && (
          <div className="relative ms-auto w-full max-w-[240px]">
            <Search className="pointer-events-none absolute start-2.5 top-1/2 size-3.5 -translate-y-1/2 text-ink-400" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={t("searchSkills")}
              className="h-8 w-full rounded-lg border border-white/[0.07] bg-white/[0.03] ps-8 pe-2 text-[11.5px] text-ink-200 outline-none focus:border-violet-400/30"
            />
          </div>
        )}
      </div>

      {tab === "installed" ? (
        <>
          <div className="mb-4 flex flex-wrap gap-1.5">
            {["all", ...categories].map((c) => (
              <button
                key={c}
                onClick={() => setCategory(c)}
                className={cn(
                  "rounded-full border px-2.5 py-1 text-[10.5px] transition-colors",
                  category === c ? "border-violet-400/40 bg-violet-500/12 text-violet-200" : "border-white/[0.07] text-ink-400 hover:text-ink-200"
                )}
              >
                {c === "all" ? t("allCategories") : c}
              </button>
            ))}
          </div>

          {loading && !skills.length ? (
            <div className="grid gap-3 sm:grid-cols-2">
              {[0, 1, 2, 3].map((i) => (
                <div key={i} className="h-40 animate-pulse rounded-2xl border border-white/[0.06] bg-white/[0.02]" />
              ))}
            </div>
          ) : (
            <div className="grid gap-3 md:grid-cols-2">
              {filtered.map((skill) => (
                <div
                  key={skill.id}
                  className={cn(
                    "group relative flex flex-col rounded-2xl border p-4 transition-colors",
                    skill.enabled ? "border-violet-400/20 bg-gradient-to-br from-violet-500/[0.07] to-transparent" : "border-white/[0.07] bg-white/[0.015] hover:border-white/[0.12]"
                  )}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className={cn("grid size-7 place-items-center rounded-lg", skill.enabled ? "bg-violet-500/20 text-violet-200" : "bg-white/[0.05] text-ink-400")}>
                        <Sparkles className="size-3.5" />
                      </span>
                      <div>
                        <h3 className="text-[13px] font-medium text-ink-100">{skill.name}</h3>
                        <p className="text-[9.5px] uppercase tracking-[0.12em] text-ink-400">{skill.category}</p>
                      </div>
                    </div>
                    <div className="flex shrink-0 items-center gap-1.5">
                      <button
                        onClick={() => pin(skill)}
                        className={cn(
                          "grid size-6 place-items-center rounded-md transition-colors",
                          skill.pinned ? "bg-amber-400/20 text-amber-300" : "text-ink-500 hover:bg-white/[0.06] hover:text-ink-200"
                        )}
                        aria-label={skill.pinned ? (locale === "fa" ? "حذف از پین" : "Unpin skill") : (locale === "fa" ? "پین برای همیشه" : "Pin skill")}
                        title={skill.pinned ? (locale === "fa" ? "پین‌شده — همیشه تزریق می‌شود" : "Pinned — always injected") : (locale === "fa" ? "پین کردن" : "Pin")}
                      >
                        <Star className="size-3" fill={skill.pinned ? "currentColor" : "none"} />
                      </button>
                      <button
                        onClick={() => toggle(skill)}
                        className={cn("relative h-[18px] w-8 shrink-0 rounded-full p-0.5 transition-colors", skill.enabled ? "bg-violet-500/80" : "bg-white/10")}
                        aria-label={skill.enabled ? t("disable") : t("enable")}
                      >
                        <span className={cn("block size-3.5 rounded-full bg-white shadow transition-transform", skill.enabled && "translate-x-3.5 rtl:-translate-x-3.5")} />
                      </button>
                    </div>
                  </div>
                  <p className="mt-2.5 flex-1 text-[11.5px] leading-relaxed text-ink-300/90">{skill.description}</p>
                  <div className="mt-3 flex flex-wrap items-center gap-1.5">
                    {skill.builtin ? (
                      <span className="chip !py-0.5 !text-[9px]">{t("builtin")}</span>
                    ) : (
                      <span className="chip !py-0.5 !text-[9px]">{t("custom")}</span>
                    )}
                    {skill.tags.slice(0, 3).map((tag) => (
                      <span key={tag} className="chip !py-0.5 !text-[9px]">#{tag}</span>
                    ))}
                    {skill.pinned && (
                      <span className="rounded bg-amber-500/10 px-1 py-0.5 text-[8.5px] text-amber-300">
                        {locale === "fa" ? "پین‌شده" : "pinned"}
                      </span>
                    )}
                    {injected.has(skill.id) && (
                      <span className="rounded bg-emerald-500/10 px-1 py-0.5 text-[8.5px] text-emerald-300">
                        {injection?.reasons?.[skill.id] === "match" ? (locale === "fa" ? "مرتبط" : "matched") : locale === "fa" ? "در پرامپت" : "in prompt"}
                      </span>
                    )}
                    {skipped.has(skill.id) && (
                      <span className="rounded bg-amber-500/10 px-1 py-0.5 text-[8.5px] text-amber-300">
                        {locale === "fa" ? "جا نشد" : "over budget"}
                      </span>
                    )}
                    <span className="ms-auto text-[9.5px] text-ink-400">{formatNumber(skill.tokens || 0)} tok</span>
                  </div>
                  <div className="mt-2 flex items-center gap-2 border-t border-white/[0.05] pt-2">
                    {skill.source.startsWith("http") ? (
                      <a href={skill.source} target="_blank" rel="noreferrer" className="flex items-center gap-1 text-[9.5px] text-ink-400 hover:text-violet-300">
                        <ExternalLink className="size-2.5" /> {t("sourceRepo")}
                      </a>
                    ) : (
                      <span className="text-[9.5px] text-ink-400/60">v{skill.version || "1.0.0"}</span>
                    )}
                    {!skill.builtin && (
                      <button onClick={() => remove(skill)} className="ms-auto flex items-center gap-1 text-[9.5px] text-ink-400 hover:text-rose-300">
                        <Trash2 className="size-2.5" /> {t("remove")}
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </>
      ) : (
        <div>
          <div className="mb-3 flex gap-2">
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute start-2.5 top-1/2 size-3.5 -translate-y-1/2 text-ink-400" />
              <input
                value={discoverQuery}
                onChange={(e) => setDiscoverQuery(e.target.value)}
                onKeyDown={(e) => e.key === "Enter" && void discover()}
                placeholder="Search GitHub for skills, MCP servers, design systems…"
                className="input ps-8"
              />
            </div>
            <button onClick={() => void discover()} disabled={discovering} className="btn btn-primary !text-[11.5px]">
              {discovering ? <Loader2 className="size-3.5 animate-spin" /> : <Search className="size-3.5" />} {t("search")}
            </button>
          </div>
          {discoverNote && <p className="mb-2 text-[10.5px] text-amber-300/80">{discoverNote}</p>}
          <div className="grid gap-2.5 md:grid-cols-2">
            {repos.map((r) => (
              <div key={r.fullName} className="flex flex-col rounded-xl border border-white/[0.07] bg-white/[0.02] p-3.5">
                <div className="flex items-center justify-between gap-2">
                  <a href={r.url} target="_blank" rel="noreferrer" className="flex min-w-0 items-center gap-2 text-[12.5px] font-medium text-ink-100 hover:text-violet-300">
                    <GitHubIcon className="size-3.5 shrink-0" />
                    <span className="truncate">{r.fullName}</span>
                  </a>
                  {r.stars !== null && (
                    <span className="flex shrink-0 items-center gap-1 text-[10px] text-ink-400">
                      <Star className="size-2.5" /> {formatNumber(r.stars)}
                    </span>
                  )}
                </div>
                <p className="mt-1.5 flex-1 text-[11px] leading-relaxed text-ink-400">{r.description || "No description"}</p>
                <button
                  onClick={() => void installFromGithub(r.fullName)}
                  disabled={installing}
                  className="btn mt-2.5 w-full justify-center !py-1.5 !text-[11px]"
                >
                  <Download className="size-3" /> {t("install")}
                </button>
              </div>
            ))}
            {!repos.length && !discovering && <p className="text-[11.5px] text-ink-400">{t("empty")}</p>}
          </div>
        </div>
      )}

      {installOpen && (
        <div className="fixed inset-0 z-[70] grid place-items-center bg-black/60 p-4 backdrop-blur-sm" onClick={() => setInstallOpen(false)}>
          <div className="w-full max-w-md rounded-2xl border border-white/10 bg-[#0c0c14] p-5 fade-up" onClick={(e) => e.stopPropagation()}>
            <div className="mb-1 flex items-center justify-between">
              <h3 className="flex items-center gap-2 text-[14px] font-medium text-ink-100">
                <Plus className="size-4 text-violet-300" /> {t("installFromGithub")}
              </h3>
              <button onClick={() => setInstallOpen(false)} className="text-ink-400 hover:text-ink-100"><X className="size-4" /></button>
            </div>
            <p className="mb-3 text-[11px] leading-relaxed text-ink-400">
              {locale === "fa"
                ? "آدرس ریپو یا فایل SKILL.md را وارد کنید. فرمت Agent Skills خودکار شناسایی می‌شود؛ اگر SKILL.md نبود، README به‌عنوان پلی‌بوک نصب می‌شود."
                : "Paste a repo or a SKILL.md path. Agent Skills format is detected automatically; if there is no SKILL.md the README becomes a repo playbook."}
            </p>
            <input
              autoFocus
              value={repo}
              onChange={(e) => setRepo(e.target.value)}
              onKeyDown={(e) => e.key === "Enter" && void installFromGithub()}
              placeholder="anthropics/skills  ·  owner/repo/tree/main/skills/design"
              className="input font-mono !text-[11.5px]"
            />
            <div className="mt-3 flex justify-end gap-2">
              <button onClick={() => setInstallOpen(false)} className="btn">{t("cancel")}</button>
              <button onClick={() => void installFromGithub()} disabled={installing || !repo.trim()} className="btn btn-primary">
                {installing ? <Loader2 className="size-3.5 animate-spin" /> : <Download className="size-3.5" />}
                {installing ? t("loading") : t("install")}
              </button>
            </div>
          </div>
        </div>
      )}
    </PageShell>
  );
}

function Stat({ label, value, hint }: { label: string; value: string; hint: string }) {
  return (
    <div className="rounded-xl border border-white/[0.07] bg-white/[0.02] px-3.5 py-3">
      <p className="text-[10px] uppercase tracking-[0.12em] text-ink-400">{label}</p>
      <p className="mt-1 text-[20px] font-semibold tracking-tight text-ink-100">{value}</p>
      <p className="text-[10px] text-ink-400/70">{hint}</p>
    </div>
  );
}
