"use client";

import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { useMemo, useState } from "react";
import {
  Clapperboard,
  Code2,
  FolderOpen,
  MessageSquare,
  PanelLeftClose,
  PanelLeftOpen,
  Pin,
  Plus,
  Search,
  Settings,
  Smartphone,
  Timer,
  Trash2,
  WandSparkles,
  X,
  Plug,
  Command,
} from "lucide-react";
import { useI18n } from "@/lib/i18n";
import { usePrefs, useThreads } from "@/lib/client/store";
import { useResource } from "@/lib/client/hooks";
import type { ProviderInfo } from "@/lib/types";
import { cn, formatNumber, timeAgo } from "@/lib/utils";
import { Logo } from "./brand";

const NAV = [
  { href: "/", key: "chats", icon: MessageSquare },
  { href: "/studio", key: "studio", icon: Clapperboard },
  { href: "/code", key: "code", icon: Code2 },
  { href: "/build", key: "build", icon: Smartphone },
  { href: "/workspace", key: "workspace", icon: FolderOpen },
  { href: "/skills", key: "skills", icon: WandSparkles },
  { href: "/connectors", key: "connectors", icon: Plug },
  { href: "/tasks", key: "tasks", icon: Timer },
] as const;

export function Sidebar({
  mobileOpen,
  onCloseMobile,
  onOpenPalette,
  onNewChat,
}: {
  mobileOpen: boolean;
  onCloseMobile: () => void;
  onOpenPalette: () => void;
  onNewChat: () => void;
}) {
  const { t, locale, setLocale } = useI18n();
  const pathname = usePathname();
  const router = useRouter();
  const { threads, activeId, setActive, remove, togglePin } = useThreads();
  const { sidebarCollapsed, set } = usePrefs();
  const [query, setQuery] = useState("");
  const { data: usage } = useResource<{
    today: { total: number; savedTokens: number; requests: number };
  }>("/api/usage");
  const { data: providerData } = useResource<{ providers: ProviderInfo[] }>("/api/providers");

  const collapsed = sidebarCollapsed;
  const ready = providerData?.providers.some((p) => p.hasKey && p.enabled && p.id !== "demo");

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const list = q ? threads.filter((x) => x.title.toLowerCase().includes(q)) : threads;
    return [...list].sort((a, b) => Number(b.pinned || 0) - Number(a.pinned || 0) || b.updatedAt - a.updatedAt);
  }, [threads, query]);

  const groups = useMemo(() => {
    const now = new Date();
    const startToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    const startYesterday = startToday - 86400000;
    const pinned = filtered.filter((x) => x.pinned);
    const rest = filtered.filter((x) => !x.pinned);
    const today = rest.filter((x) => x.updatedAt >= startToday);
    const yesterday = rest.filter((x) => x.updatedAt >= startYesterday && x.updatedAt < startToday);
    const earlier = rest.filter((x) => x.updatedAt < startYesterday);
    return { pinned, today, yesterday, earlier };
  }, [filtered]);

  const openThread = (id: string) => {
    setActive(id);
    if (pathname !== "/") router.push("/");
    onCloseMobile();
  };

  const newChat = () => {
    onNewChat();
    if (pathname !== "/") router.push("/");
    onCloseMobile();
  };

  const renderItem = (id: string, title: string, updatedAt: number, pinned?: boolean) => (
    <div key={id} className="group relative">
      <button
        onClick={() => openThread(id)}
        className={cn(
          "flex w-full items-center gap-2 rounded-lg py-2 pe-14 ps-2.5 text-start text-[12.5px] transition-colors",
          activeId === id && pathname === "/"
            ? "bg-white/[0.07] text-ink-100"
            : "text-ink-300 hover:bg-white/[0.04] hover:text-ink-100"
        )}
        title={title}
      >
        <span className={cn("size-1.5 shrink-0 rounded-full", pinned ? "bg-violet-400" : "bg-white/15")} />
        <span className="min-w-0 flex-1 truncate">{title}</span>
        <span className="absolute end-8 text-[10px] text-ink-400 opacity-0 transition-opacity group-hover:opacity-0">
          {timeAgo(updatedAt, locale)}
        </span>
      </button>
      <div className="absolute end-1 top-1/2 flex -translate-y-1/2 items-center gap-0.5 opacity-0 transition-opacity group-hover:opacity-100">
        <button
          className="grid size-6 place-items-center rounded-md text-ink-400 hover:bg-white/10 hover:text-ink-100"
          onClick={(e) => {
            e.stopPropagation();
            togglePin(id);
          }}
          aria-label={pinned ? t("unpin") : t("pin")}
        >
          <Pin className={cn("size-3", pinned && "text-violet-400")} />
        </button>
        <button
          className="grid size-6 place-items-center rounded-md text-ink-400 hover:bg-rose-500/15 hover:text-rose-300"
          onClick={(e) => {
            e.stopPropagation();
            remove(id);
          }}
          aria-label={t("delete")}
        >
          <Trash2 className="size-3" />
        </button>
      </div>
    </div>
  );

  const body = (
    <div className="flex h-full min-h-0 flex-col">
      <div className={cn("flex items-center justify-between px-3 pb-3 pt-3.5", collapsed && "justify-center px-2")}>
        {collapsed ? <Logo mark /> : <Logo />}
        <button
          onClick={() => set({ sidebarCollapsed: !collapsed })}
          className={cn("hidden size-7 place-items-center rounded-lg text-ink-400 hover:bg-white/5 hover:text-ink-100 lg:grid", collapsed && "hidden")}
          aria-label="Collapse sidebar"
        >
          <PanelLeftClose className="size-4" />
        </button>
        <button onClick={onCloseMobile} className="grid size-7 place-items-center rounded-lg text-ink-400 hover:bg-white/5 lg:hidden" aria-label={t("close")}>
          <X className="size-4" />
        </button>
      </div>

      <div className={cn("px-3", collapsed && "px-2")}>
        <button
          onClick={newChat}
          className={cn(
            "group flex w-full items-center gap-2 rounded-xl border border-white/10 bg-white/[0.04] px-2.5 py-2 text-[12.5px] font-medium text-ink-100 transition-all hover:border-violet-400/40 hover:bg-violet-500/10",
            collapsed && "justify-center px-0"
          )}
        >
          <Plus className="size-4 text-violet-300" />
          {!collapsed && <span className="flex-1 text-start">{t("newChat")}</span>}
          {!collapsed && <kbd className="key">⌘J</kbd>}
        </button>
      </div>

      <div className={cn("px-3 pt-2.5", collapsed && "px-2")}>
        {collapsed ? (
          <button
            onClick={onOpenPalette}
            className="grid w-full place-items-center rounded-lg py-2 text-ink-400 hover:bg-white/5 hover:text-ink-100"
            aria-label={t("search")}
          >
            <Search className="size-4" />
          </button>
        ) : (
          <div className="relative">
            <Search className="pointer-events-none absolute start-2.5 top-1/2 size-3.5 -translate-y-1/2 text-ink-400" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={`${t("search")}…`}
              className="h-8 w-full rounded-lg border border-transparent bg-white/[0.03] ps-8 pe-8 text-[12px] text-ink-200 outline-none transition-colors placeholder:text-ink-400 focus:border-white/10 focus:bg-white/[0.05]"
            />
            <button onClick={onOpenPalette} className="absolute end-1.5 top-1/2 -translate-y-1/2 rounded p-1 text-ink-400 hover:bg-white/10" aria-label={t("commandPalette")}>
              <Command className="size-3" />
            </button>
          </div>
        )}
      </div>

      <nav className={cn("mt-3 flex flex-col gap-0.5 px-3", collapsed && "px-2")}>
        {NAV.map((item) => {
          const active = pathname === item.href;
          const Icon = item.icon;
          return (
            <Link
              key={item.href}
              href={item.href}
              onClick={onCloseMobile}
              title={collapsed ? t(item.key) : undefined}
              className={cn(
                "group relative flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[12.5px] transition-colors",
                active ? "bg-white/[0.06] text-ink-100" : "text-ink-300 hover:bg-white/[0.04] hover:text-ink-100",
                collapsed && "justify-center px-0"
              )}
            >
              {active && <span className="absolute start-0 top-1/2 h-4 w-[2px] -translate-y-1/2 rounded-full bg-violet-400" />}
              <Icon className={cn("size-4 shrink-0", active ? "text-violet-300" : "text-ink-400 group-hover:text-ink-200")} />
              {!collapsed && <span className="flex-1">{t(item.key)}</span>}
            </Link>
          );
        })}
      </nav>

      <div className={cn("mt-4 flex min-h-0 flex-1 flex-col px-3", collapsed && "px-2")}>
        {!collapsed && (
          <div className="mb-1.5 flex items-center justify-between px-1">
            <span className="text-[10px] font-medium uppercase tracking-[0.14em] text-ink-400">{t("chats")}</span>
            <span className="text-[10px] text-ink-400">{threads.length}</span>
          </div>
        )}
        <div className="scroll -mx-1 min-h-0 flex-1 overflow-y-auto px-1 pb-2">
          {!filtered.length && !collapsed && <p className="px-1 py-3 text-[11.5px] leading-relaxed text-ink-400">{t("noChats")}</p>}
          {collapsed && filtered.slice(0, 12).map((th) => (
            <button
              key={th.id}
              onClick={() => openThread(th.id)}
              title={th.title}
              className={cn(
                "mb-1 grid size-full place-items-center rounded-lg py-2 text-[11px] text-ink-400 hover:bg-white/5 hover:text-ink-100",
                activeId === th.id && "bg-white/[0.07] text-ink-100"
              )}
            >
              {th.title.slice(0, 1).toUpperCase()}
            </button>
          ))}
          {!collapsed && (
            <>
              {groups.pinned.length > 0 && (
                <Section label={t("pin")}>
                  {groups.pinned.map((x) => renderItem(x.id, x.title, x.updatedAt, true))}
                </Section>
              )}
              {groups.today.length > 0 && <Section label={t("today")}>{groups.today.map((x) => renderItem(x.id, x.title, x.updatedAt))}</Section>}
              {groups.yesterday.length > 0 && (
                <Section label={t("yesterday")}>{groups.yesterday.map((x) => renderItem(x.id, x.title, x.updatedAt))}</Section>
              )}
              {groups.earlier.length > 0 && (
                <Section label={t("earlier")}>{groups.earlier.map((x) => renderItem(x.id, x.title, x.updatedAt))}</Section>
              )}
            </>
          )}
        </div>
      </div>

      <div className={cn("mt-auto border-t border-white/[0.06] p-3", collapsed && "p-2")}>
        {!collapsed ? (
          <div className="mb-2 rounded-xl border border-white/[0.06] bg-white/[0.02] p-2.5">
            <div className="flex items-center justify-between text-[10.5px] text-ink-400">
              <span>{t("todaysUsage")}</span>
              <span className={cn("rounded-full px-1.5 py-0.5 text-[9px]", ready ? "bg-emerald-500/10 text-emerald-300" : "bg-amber-500/10 text-amber-300")}>
                {ready ? t("ready") : t("demoBadge")}
              </span>
            </div>
            <div className="mt-1.5 flex items-baseline gap-1.5">
              <span className="text-[15px] font-semibold text-ink-100">{formatNumber(usage?.today.total || 0)}</span>
              <span className="text-[10px] text-ink-400">tokens</span>
              {Boolean(usage?.today.savedTokens) && (
                <span className="ms-auto text-[10px] text-emerald-400">−{formatNumber(usage?.today.savedTokens || 0)} {t("tokensSaved")}</span>
              )}
            </div>
            <div className="mt-2 h-1 overflow-hidden rounded-full bg-white/5">
              <div
                className="h-full rounded-full bg-gradient-to-r from-violet-500 to-cyan-400"
                style={{ width: `${Math.min(100, ((usage?.today.total || 0) / 100000) * 100)}%` }}
              />
            </div>
          </div>
        ) : null}
        <div className={cn("flex items-center gap-1", collapsed && "flex-col")}>
          <Link
            href="/settings"
            onClick={onCloseMobile}
            className={cn(
              "flex flex-1 items-center gap-2 rounded-lg px-2 py-1.5 text-[12px] text-ink-300 hover:bg-white/5 hover:text-ink-100",
              collapsed && "justify-center px-0"
            )}
            title={t("settings")}
          >
            <Settings className="size-4 text-ink-400" />
            {!collapsed && <span>{t("settings")}</span>}
          </Link>
          {!collapsed && (
            <button
              onClick={() => setLocale(locale === "en" ? "fa" : "en")}
              className="rounded-lg px-2 py-1.5 text-[11px] font-medium text-ink-300 hover:bg-white/5 hover:text-ink-100"
              title={t("switchLang")}
            >
              {locale === "en" ? "فا" : "EN"}
            </button>
          )}
          {collapsed && (
            <button
              onClick={() => set({ sidebarCollapsed: false })}
              className="mt-1 grid size-7 place-items-center rounded-lg text-ink-400 hover:bg-white/5 hover:text-ink-100"
              aria-label="Expand sidebar"
            >
              <PanelLeftOpen className="size-4" />
            </button>
          )}
        </div>
      </div>
    </div>
  );

  return (
    <>
      <aside
        className={cn(
          "relative z-30 hidden h-dvh shrink-0 border-e border-white/[0.06] bg-[#08080d]/80 backdrop-blur-xl transition-[width] duration-200 lg:block",
          collapsed ? "w-[68px]" : "w-[264px]"
        )}
      >
        {body}
      </aside>

      <div className={cn("fixed inset-0 z-50 lg:hidden", mobileOpen ? "pointer-events-auto" : "pointer-events-none")}>
        <div
          className={cn("absolute inset-0 bg-black/60 backdrop-blur-sm transition-opacity", mobileOpen ? "opacity-100" : "opacity-0")}
          onClick={onCloseMobile}
        />
        <aside
          className={cn(
            "absolute inset-y-0 start-0 w-[280px] border-e border-white/10 bg-[#08080d] shadow-2xl transition-transform duration-250",
            mobileOpen ? "translate-x-0" : "-translate-x-full rtl:translate-x-full"
          )}
        >
          {body}
        </aside>
      </div>
    </>
  );
}

function Section({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="mb-2">
      <p className="px-1.5 pb-1 pt-1.5 text-[9.5px] font-medium uppercase tracking-[0.14em] text-ink-400/70">{label}</p>
      <div className="flex flex-col gap-0.5">{children}</div>
    </div>
  );
}
