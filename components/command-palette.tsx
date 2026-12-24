"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import {
  Brain,
  Clapperboard,
  Code2,
  FolderOpen,
  Globe2,
  Search,
  Smartphone,
  Telescope,
  Languages,
  MessageSquare,
  Plug,
  Plus,
  Settings,
  Sparkles,
  Timer,
  WandSparkles,
  CornerDownLeft,
} from "lucide-react";
import { useI18n } from "@/lib/i18n";
import { usePrefs, useThreads } from "@/lib/client/store";
import { cn } from "@/lib/utils";

interface Item {
  id: string;
  label: string;
  hint?: string;
  icon: React.ElementType;
  run: () => void;
}

export function CommandPalette({
  open,
  onClose,
  onNewChat,
}: {
  open: boolean;
  onClose: () => void;
  onNewChat: () => void;
}) {
  const { t, setLocale, locale } = useI18n();
  const router = useRouter();
  const { threads, setActive } = useThreads();
  const { agentMode, set } = usePrefs();
  const chooseMode = (mode: "agent" | "think" | "deep" | "google" | "code" | "search" | "chat") => {
    set({ mode, agentMode: mode !== "chat" });
    if (mode === "code") router.push("/code");
    onClose();
  };
  const [query, setQuery] = useState("");
  const [index, setIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (open) {
      setQuery("");
      setIndex(0);
      setTimeout(() => inputRef.current?.focus(), 20);
    }
  }, [open]);

  const items = useMemo<Item[]>(() => {
    const nav: Item[] = [
      { id: "new", label: t("newChatCmd"), hint: "⌘J", icon: Plus, run: () => { onNewChat(); onClose(); } },
      {
        id: "agent",
        label: t("toggleAgent"),
        hint: agentMode ? "on" : "off",
        icon: Sparkles,
        run: () => {
          set({ agentMode: !agentMode });
          onClose();
        },
      },
      { id: "mode-think", label: "Mode: Deep Think", icon: Brain, run: () => chooseMode("think") },
      { id: "mode-deep", label: "Mode: Deep Find", icon: Telescope, run: () => chooseMode("deep") },
      { id: "mode-google", label: "Mode: Google Search", icon: Globe2, run: () => chooseMode("google") },
      { id: "mode-search", label: "Mode: Web Search", icon: Search, run: () => chooseMode("search") },
      { id: "studio", label: t("studio"), icon: Clapperboard, run: () => { router.push("/studio"); onClose(); } },
      { id: "code", label: "Darli Code", icon: Code2, run: () => { chooseMode("code"); } },
      { id: "build", label: t("build"), icon: Smartphone, run: () => { router.push("/build"); onClose(); } },
      { id: "workspace", label: t("workspace"), icon: FolderOpen, run: () => { router.push("/workspace"); onClose(); } },
      { id: "skills", label: t("skills"), icon: WandSparkles, run: () => { router.push("/skills"); onClose(); } },
      { id: "connectors", label: t("connectors"), icon: Plug, run: () => { router.push("/connectors"); onClose(); } },
      { id: "tasks", label: t("tasks"), icon: Timer, run: () => { router.push("/tasks"); onClose(); } },
      { id: "settings", label: t("openSettings"), icon: Settings, run: () => { router.push("/settings"); onClose(); } },
      {
        id: "lang",
        label: `${t("switchLang")} → ${locale === "en" ? "فارسی" : "English"}`,
        icon: Languages,
        run: () => { setLocale(locale === "en" ? "fa" : "en"); onClose(); },
      },
    ];
    const chatItems: Item[] = threads.slice(0, 8).map((th) => ({
      id: `t-${th.id}`,
      label: th.title,
      hint: "chat",
      icon: MessageSquare,
      run: () => {
        setActive(th.id);
        router.push("/");
        onClose();
      },
    }));
    return [...nav, ...chatItems];
  }, [agentMode, locale, onClose, onNewChat, router, set, setActive, setLocale, t, threads]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return items;
    return items.filter((i) => i.label.toLowerCase().includes(q));
  }, [items, query]);

  useEffect(() => {
    if (!open) return;
    const handler = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        onClose();
      } else if (e.key === "ArrowDown") {
        e.preventDefault();
        setIndex((i) => Math.min(filtered.length - 1, i + 1));
      } else if (e.key === "ArrowUp") {
        e.preventDefault();
        setIndex((i) => Math.max(0, i - 1));
      } else if (e.key === "Enter") {
        e.preventDefault();
        filtered[index]?.run();
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [open, filtered, index, onClose]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-[80] grid place-items-start justify-center bg-black/55 px-4 pt-[14vh] backdrop-blur-sm" onClick={onClose}>
      <div
        className="w-full max-w-[560px] overflow-hidden rounded-2xl border border-white/10 bg-[#0c0c14]/95 shadow-[0_40px_120px_-20px_rgba(0,0,0,.9)] fade-up"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center gap-2.5 border-b border-white/[0.07] px-4">
          <span className="text-ink-400">
            <svg viewBox="0 0 24 24" className="size-4" fill="none" stroke="currentColor" strokeWidth="1.8">
              <circle cx="11" cy="11" r="7" />
              <path d="m20 20-3.5-3.5" strokeLinecap="round" />
            </svg>
          </span>
          <input
            ref={inputRef}
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              setIndex(0);
            }}
            placeholder={t("searchCommands")}
            className="h-12 flex-1 bg-transparent text-[14px] text-ink-100 outline-none placeholder:text-ink-400"
          />
          <kbd className="key">ESC</kbd>
        </div>
        <div className="scroll max-h-[46vh] overflow-y-auto p-2">
          {!filtered.length && <p className="px-3 py-6 text-center text-[12.5px] text-ink-400">{t("empty")}</p>}
          {filtered.map((item, i) => {
            const Icon = item.icon;
            return (
              <button
                key={item.id}
                onClick={item.run}
                onMouseEnter={() => setIndex(i)}
                className={cn(
                  "flex w-full items-center gap-3 rounded-xl px-3 py-2.5 text-start text-[13px] transition-colors",
                  i === index ? "bg-violet-500/15 text-ink-100" : "text-ink-300 hover:bg-white/[0.05]"
                )}
              >
                <Icon className={cn("size-4", i === index ? "text-violet-300" : "text-ink-400")} />
                <span className="min-w-0 flex-1 truncate">{item.label}</span>
                {item.hint && <span className="rounded-md bg-white/5 px-1.5 py-0.5 text-[10px] text-ink-400">{item.hint}</span>}
                {i === index && <CornerDownLeft className="size-3 text-ink-400" />}
              </button>
            );
          })}
        </div>
        <div className="flex items-center justify-between border-t border-white/[0.07] px-4 py-2 text-[10.5px] text-ink-400">
          <span>↑↓ navigate · ↵ run</span>
          <span className="flex items-center gap-1">
            <span className="size-1.5 rounded-full bg-emerald-400" /> {t("poweredBy")}
          </span>
        </div>
      </div>
    </div>
  );
}
