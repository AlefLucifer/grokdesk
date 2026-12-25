"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { Check, ChevronDown, Cpu, Eye, Image as ImageIcon, Search, Sparkles, Video, Wrench, Zap } from "lucide-react";
import { useResource } from "@/lib/client/hooks";
import type { ModelInfo, ModelKind, ProviderInfo } from "@/lib/types";
import { useI18n } from "@/lib/i18n";
import { cn, cxNumber } from "@/lib/utils";
import { AnchoredPopover } from "@/components/ui/anchored-popover";

const DEMO_PROVIDER: ProviderInfo = {
  id: "demo",
  name: "Demo Engine",
  baseUrl: "demo://local",
  kind: "demo",
  enabled: true,
  hasKey: true,
  models: [{ id: "demo-engine", label: "Demo Engine", tools: true, kind: "chat" }],
  note: "Zero-key offline engine",
};

function kindIcon(kind: ModelKind | undefined) {
  if (kind === "image") return ImageIcon;
  if (kind === "video") return Video;
  return Cpu;
}

export function ModelPicker({
  providerId,
  model,
  onChange,
  align = "start",
  kinds = ["chat"],
  includeDemo = true,
  width = 380,
  label,
  emptyHint,
  allowCustom = false,
}: {
  providerId: string;
  model: string;
  onChange: (providerId: string, model: string) => void;
  align?: "start" | "end";
  /** Which model families this picker may select. */
  kinds?: ModelKind[];
  includeDemo?: boolean;
  width?: number;
  label?: string;
  emptyHint?: string;
  /** Keep a manually typed model id even when /models does not list it. */
  allowCustom?: boolean;
}) {
  const { t } = useI18n();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState("");
  const triggerRef = useRef<HTMLButtonElement>(null);
  const { data, refresh } = useResource<{ providers: ProviderInfo[] }>("/api/providers");
  const wasOpen = useRef(false);
  const lastCorrection = useRef("");

  useEffect(() => {
    if (open && !wasOpen.current) void refresh();
    wasOpen.current = open;
  }, [open, refresh]);

  const kindKey = kinds.join(",");
  const providers = useMemo(() => {
    const ready = (data?.providers ?? []).filter((p) => p.id !== "demo" && p.hasKey && p.enabled);
    const demo = includeDemo ? [DEMO_PROVIDER] : [];
    return [...demo, ...ready];
  }, [data, includeDemo]);

  const modelsFor = (provider: ProviderInfo) =>
    provider.models.filter((m) => kinds.includes((m.kind ?? "chat") as ModelKind));

  // Never show a stale or invented selection: if the chosen provider/model is
  // not in the live catalog, move to the first available option.
  useEffect(() => {
    // Wait for the live catalog before "correcting" a persisted provider choice.
    if (!data?.providers) return;
    if (allowCustom && providerId && model.trim()) return;
    const current = providers.find((p) => p.id === providerId && modelsFor(p).length);
    const first = providers.find((p) => modelsFor(p).length);
    let next: { providerId: string; model: string } | null = null;
    if (!current && first) next = { providerId: first.id, model: modelsFor(first)[0].id };
    else if (current && !modelsFor(current).some((m) => m.id === model)) {
      next = { providerId: current.id, model: modelsFor(current)[0].id };
    }
    if (!next) return;
    const key = `${next.providerId}/${next.model}`;
    if (lastCorrection.current === key) return;
    lastCorrection.current = key;
    onChange(next.providerId, next.model);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [data, providers, providerId, model, kindKey, onChange, allowCustom]);

  const active = providers.find((p) => p.id === providerId);
  const activeModel = active ? modelsFor(active).find((m) => m.id === model) : undefined;
  const display = label || (providerId === "demo" ? "Demo Engine" : activeModel?.label || model || "Select model");
  const currentKind = (activeModel?.kind ?? (kinds[0] as ModelKind)) || "chat";
  const TriggerIcon = kindIcon(currentKind);

  const filtered = providers
    .map((provider) => {
      const models = modelsFor(provider).filter((m) => {
        const q = query.trim().toLowerCase();
        return !q || m.id.toLowerCase().includes(q) || (m.label || "").toLowerCase().includes(q);
      });
      return { provider, models };
    })
    .filter((group) => group.models.length);

  return (
    <div className="min-w-0">
      <button
        ref={triggerRef}
        onClick={() => setOpen((v) => !v)}
        className={cn(
          "flex min-w-0 max-w-[168px] items-center gap-1.5 rounded-lg border border-white/[0.07] bg-white/[0.03] px-2 py-1.5 text-[11.5px] text-ink-200 transition-colors hover:border-white/15 hover:bg-white/[0.06] sm:max-w-[250px]",
          open && "border-white/15 bg-white/[0.06]"
        )}
        aria-haspopup="listbox"
        aria-expanded={open}
        title={`${t("model")}: ${display}`}
      >
        <TriggerIcon className="size-3 shrink-0 text-violet-300/80" />
        <span className="truncate font-medium">{display}</span>
        <ChevronDown className={cn("size-3 shrink-0 text-ink-400 transition-transform", open && "rotate-180")} />
      </button>

      <AnchoredPopover open={open} anchorRef={triggerRef} onClose={() => setOpen(false)} align={align} width={width} maxHeight={470}>
        <div className="flex shrink-0 items-center gap-2 border-b border-white/[0.07] px-3">
          <Search className="size-3.5 text-ink-400" />
          <input
            autoFocus
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder={`${label || t("model")}…`}
            className="h-10 flex-1 bg-transparent text-[12px] text-ink-100 outline-none placeholder:text-ink-400"
          />
          <button onClick={() => void refresh()} className="rounded p-1 text-[11px] text-ink-400 hover:bg-white/5 hover:text-ink-100" title={t("syncModels")}>
            ↻
          </button>
        </div>

        <div className="scroll min-h-0 flex-1 overflow-y-auto overscroll-contain p-1.5">
          {filtered.map(({ provider, models }) => (
            <div key={provider.id} className="mb-1">
              <div className="flex items-center justify-between px-2 py-1.5">
                <span className="text-[9.5px] font-medium uppercase tracking-[0.14em] text-ink-400">{provider.name}</span>
                <span className={cn("text-[9px]", provider.id === "demo" ? "text-amber-400/90" : "text-emerald-400/80")}>
                  {provider.id === "demo" ? t("demoBadge") : `${modelsFor(provider).length} ${t("models")}`}
                </span>
              </div>
              {models.map((m) => {
                const selected = provider.id === providerId && m.id === model;
                const Icon = kindIcon(m.kind);
                return (
                  <button
                    key={`${provider.id}-${m.id}`}
                    onClick={() => {
                      onChange(provider.id, m.id);
                      setOpen(false);
                    }}
                    className={cn(
                      "flex w-full items-start gap-2 rounded-lg px-2 py-1.5 text-start transition-colors",
                      selected ? "bg-violet-500/15" : "hover:bg-white/[0.05]"
                    )}
                  >
                    <div className="mt-0.5 grid size-6 shrink-0 place-items-center rounded-md bg-white/[0.04] text-ink-400">
                      <Icon className="size-3" />
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-1.5">
                        <span className={cn("truncate text-[12px]", selected ? "text-ink-100" : "text-ink-200")}>{m.label || m.id}</span>
                        {selected && <Check className="size-3 shrink-0 text-violet-300" />}
                      </div>
                      <div className="mt-0.5 flex flex-wrap items-center gap-1.5 text-[9.5px] text-ink-400">
                        <span className="font-mono">{m.id}</span>
                        {m.context ? (
                          <span className="flex items-center gap-0.5">
                            <Zap className="size-2.5" /> {cxNumber(m.context)}
                          </span>
                        ) : null}
                        {m.tools && <Wrench className="size-2.5" />}
                        {m.vision && <Eye className="size-2.5" />}
                        {m.reasoning && <Sparkles className="size-2.5" />}
                      </div>
                    </div>
                  </button>
                );
              })}
            </div>
          ))}

          {!filtered.length && (
            <div className="px-3 py-8 text-center">
              <p className="text-[12px] text-ink-300">{emptyHint || (query ? `${t("empty")} — “${query}”` : `${t("models")} — ${t("empty")}`)}</p>
              <Link href="/settings" onClick={() => setOpen(false)} className="mt-2 inline-block text-[11px] text-violet-300 hover:underline">
                {t("syncModels")} →
              </Link>
            </div>
          )}
        </div>

        <div className="flex shrink-0 items-center justify-between gap-2 border-t border-white/[0.07] px-3 py-2 text-[10px] text-ink-400">
          <span>
            {currentKind === "image"
              ? "Native image model"
              : currentKind === "video"
                ? "Native video model"
                : providerId === "demo"
                  ? t("demoHint")
                  : "Live catalog"}
          </span>
          <Link href="/settings" onClick={() => setOpen(false)} className="shrink-0 hover:text-ink-200">
            {t("syncModels")} →
          </Link>
        </div>
      </AnchoredPopover>
    </div>
  );
}

export function modelFamily(model: ModelInfo): ModelKind {
  return (model.kind ?? "chat") as ModelKind;
}
