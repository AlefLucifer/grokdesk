"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { Check, ChevronDown, Cpu, Eye, Search, Sparkles, Wrench, Zap } from "lucide-react";
import { useResource } from "@/lib/client/hooks";
import type { ProviderInfo } from "@/lib/types";
import { useI18n } from "@/lib/i18n";
import { cn, cxNumber } from "@/lib/utils";

export function ModelPicker({
  providerId,
  model,
  onChange,
  align = "start",
}: {
  providerId: string;
  model: string;
  onChange: (providerId: string, model: string) => void;
  align?: "start" | "end";
}) {
  const { t } = useI18n();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState("");
  const { data, refresh } = useResource<{ providers: ProviderInfo[] }>("/api/providers");
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onClick = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    document.addEventListener("mousedown", onClick);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("mousedown", onClick);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  const providers = useMemo(() => {
    const list = data?.providers ?? [];
    const demo: ProviderInfo = {
      id: "demo",
      name: "Demo Engine",
      baseUrl: "demo://local",
      kind: "demo",
      enabled: true,
      hasKey: true,
      models: [{ id: "demo-engine", label: "Demo Engine", tools: true }],
      note: "Zero-key offline engine",
    };
    return [demo, ...list];
  }, [data]);

  const active = providers.find((p) => p.id === providerId) ?? providers[0];
  const activeModel = active?.models.find((m) => m.id === model);
  const label = providerId === "demo" ? "Demo Engine" : activeModel?.label || model;

  return (
    <div className="relative" ref={ref}>
      <button
        onClick={() => setOpen((v) => !v)}
        className="flex min-w-0 max-w-[132px] items-center gap-1.5 sm:max-w-[230px] rounded-lg border border-white/[0.07] bg-white/[0.03] px-2 py-1.5 text-[11.5px] text-ink-200 transition-colors hover:border-white/15 hover:bg-white/[0.06]"
        aria-haspopup="listbox"
        aria-expanded={open}
      >
        <span className={cn("size-1.5 shrink-0 rounded-full", providerId === "demo" ? "bg-amber-400" : "bg-emerald-400")} />
        <span className="truncate font-medium">{label}</span>
        <ChevronDown className="size-3 shrink-0 text-ink-400" />
      </button>

      {open && (
        <div
          className={cn(
            "absolute bottom-full z-50 mb-2 w-[340px] overflow-hidden rounded-xl border border-white/10 bg-[#0c0c14]/98 shadow-[0_30px_90px_-20px_rgba(0,0,0,.9)] backdrop-blur-xl fade-up",
            align === "end" ? "end-0" : "start-0"
          )}
        >
          <div className="flex items-center gap-2 border-b border-white/[0.07] px-3">
            <Search className="size-3.5 text-ink-400" />
            <input
              autoFocus
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder={`${t("model")}…`}
              className="h-9 flex-1 bg-transparent text-[12px] text-ink-100 outline-none placeholder:text-ink-400"
            />
            <button onClick={() => refresh()} className="text-[10px] text-ink-400 hover:text-ink-100">
              ↻
            </button>
          </div>
          <div className="scroll max-h-[340px] overflow-y-auto p-1.5">
            {providers.map((p) => {
              const models = p.models.filter((m) => !query || m.id.toLowerCase().includes(query.toLowerCase()) || (m.label || "").toLowerCase().includes(query.toLowerCase()));
              if (!models.length) return null;
              return (
                <div key={p.id} className="mb-1">
                  <div className="flex items-center justify-between px-2 py-1">
                    <span className="text-[9.5px] font-medium uppercase tracking-[0.14em] text-ink-400">{p.name}</span>
                    {!p.hasKey && p.id !== "demo" ? (
                      <Link href="/settings" className="text-[9.5px] text-amber-400 hover:underline">
                        {t("needsKey")}
                      </Link>
                    ) : (
                      <span className="text-[9px] text-emerald-400/80">{p.id === "demo" ? t("demoBadge") : t("ready")}</span>
                    )}
                  </div>
                  {models.map((m) => {
                    const selected = p.id === providerId && m.id === model;
                    return (
                      <button
                        key={`${p.id}-${m.id}`}
                        onClick={() => {
                          onChange(p.id, m.id);
                          setOpen(false);
                        }}
                        className={cn(
                          "flex w-full items-start gap-2 rounded-lg px-2 py-1.5 text-start transition-colors",
                          selected ? "bg-violet-500/15" : "hover:bg-white/[0.05]"
                        )}
                      >
                        <div className="mt-0.5 grid size-5 shrink-0 place-items-center rounded-md bg-white/[0.04] text-ink-400">
                          <Cpu className="size-3" />
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-1.5">
                            <span className={cn("truncate text-[12px]", selected ? "text-ink-100" : "text-ink-200")}>{m.label || m.id}</span>
                            {selected && <Check className="size-3 shrink-0 text-violet-300" />}
                          </div>
                          <div className="mt-0.5 flex flex-wrap items-center gap-1.5 text-[9.5px] text-ink-400">
                            <span className="font-mono">{m.id}</span>
                            {m.context && (
                              <span className="flex items-center gap-0.5">
                                <Zap className="size-2.5" /> {cxNumber(m.context)}
                              </span>
                            )}
                            {m.tools && <Wrench className="size-2.5" />}
                            {m.vision && <Eye className="size-2.5" />}
                            {m.reasoning && <Sparkles className="size-2.5" />}
                          </div>
                        </div>
                      </button>
                    );
                  })}
                </div>
              );
            })}
          </div>
          <div className="border-t border-white/[0.07] px-3 py-2 text-[10px] text-ink-400">
            <Link href="/settings" className="hover:text-ink-200">
              {t("syncModels")} →
            </Link>
          </div>
        </div>
      )}
    </div>
  );
}
