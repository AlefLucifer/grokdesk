"use client";

import { useRef, useState } from "react";
import { usePathname, useRouter } from "next/navigation";
import { Brain, Check, ChevronDown, Code2, Globe2, MessageSquare, Search, Sparkles, Telescope } from "lucide-react";
import { MODES, modeMeta } from "@/lib/modes";
import type { Mode } from "@/lib/types";
import { usePrefs } from "@/lib/client/store";
import { useI18n } from "@/lib/i18n";
import { cn } from "@/lib/utils";
import { AnchoredPopover } from "@/components/ui/anchored-popover";

const ICONS = {
  chat: MessageSquare,
  agent: Sparkles,
  think: Brain,
  search: Search,
  deep: Telescope,
  google: Globe2,
  code: Code2,
} as const;

export function ModePicker({ align = "start", className, showLabel = true, value }: { align?: "start" | "end"; className?: string; showLabel?: boolean; value?: Mode }) {
  const { mode: stored, set } = usePrefs();
  const mode = value ?? stored ?? "agent";
  const meta = modeMeta(mode);
  const { locale, t } = useI18n();
  const router = useRouter();
  const pathname = usePathname();
  const [open, setOpen] = useState(false);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const Icon = ICONS[mode] ?? Sparkles;

  const choose = (next: Mode) => {
    set({ mode: next, agentMode: next !== "chat" });
    setOpen(false);
    if (next === "code" && pathname !== "/code") router.push("/code");
    if (next !== "code" && pathname.startsWith("/code")) router.push("/");
  };

  return (
    <div className={cn("min-w-0", className)}>
      <button
        ref={triggerRef}
        onClick={() => setOpen((v) => !v)}
        className={cn(
          "flex min-w-0 items-center gap-1.5 rounded-lg border px-2 py-1.5 text-[11.5px] font-medium transition-colors",
          meta.ring,
          "hover:brightness-110"
        )}
        aria-haspopup="listbox"
        aria-expanded={open}
        title={`${t("mode")}: ${locale === "fa" ? meta.labelFa : meta.label}`}
      >
        <Icon className={cn("size-3.5 shrink-0", meta.accent)} />
        {showLabel && <span className="max-w-[84px] truncate text-ink-100 max-[380px]:hidden">{locale === "fa" ? meta.shortFa : meta.short}</span>}
        <ChevronDown className={cn("size-3 shrink-0 text-ink-400 transition-transform", open && "rotate-180")} />
      </button>

      <AnchoredPopover open={open} anchorRef={triggerRef} onClose={() => setOpen(false)} align={align} width={348} maxHeight={500}>
        <div className="shrink-0 border-b border-white/[0.07] px-3 py-2.5">
          <p className="text-[9.5px] font-medium uppercase tracking-[0.16em] text-ink-400">{locale === "fa" ? "حالت کار" : "Work mode"}</p>
          <p className="mt-1 text-[11px] leading-relaxed text-ink-400">
            {locale === "fa" ? "هر حالت ابزارها، پرامپت و چیدمان را عوض می‌کند." : "Each mode rewires the tools, prompt and workspace."}
          </p>
        </div>
        <div className="scroll min-h-0 flex-1 overflow-y-auto overscroll-contain p-1.5">
          {MODES.map((item) => {
            const ModeIcon = ICONS[item.id];
            const selected = item.id === mode;
            return (
              <button
                key={item.id}
                onClick={() => choose(item.id)}
                className={cn(
                  "flex w-full items-start gap-2.5 rounded-lg px-2 py-2 text-start transition-colors",
                  selected ? "bg-white/[0.07]" : "hover:bg-white/[0.045]"
                )}
              >
                <div className={cn("mt-0.5 grid size-7 shrink-0 place-items-center rounded-lg border", item.ring)}>
                  <ModeIcon className={cn("size-3.5", item.accent)} />
                </div>
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-1.5">
                    <span className="truncate text-[12px] font-medium text-ink-100">{locale === "fa" ? item.labelFa : item.label}</span>
                    {selected && <Check className="size-3 shrink-0 text-violet-300" />}
                  </div>
                  <p className="mt-0.5 text-[10px] leading-relaxed text-ink-400">{locale === "fa" ? item.descriptionFa : item.description}</p>
                </div>
              </button>
            );
          })}
        </div>
        <div className="shrink-0 border-t border-white/[0.07] px-3 py-2 text-[10px] text-ink-400">
          {locale === "fa" ? "جست‌وجو بدون کلید از DuckDuckGo استفاده می‌کند." : "Search falls back to DuckDuckGo when no search key is set."}
        </div>
      </AnchoredPopover>
    </div>
  );
}
