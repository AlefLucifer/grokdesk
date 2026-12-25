"use client";

import { useMemo, useState } from "react";
import {
  AlertCircle,
  Check,
  CheckCircle2,
  ChevronRight,
  ExternalLink,
  Loader2,
  Lock,
  Plug,
  Plus,
  RefreshCw,
  ShieldCheck,
  Trash2,
  X,
} from "lucide-react";
import { useResource } from "@/lib/client/hooks";
import { useI18n } from "@/lib/i18n";
import { CONNECTORS } from "@/lib/connectors/definitions";
import type { Connector, ConnectorDefinition, ConnectorType } from "@/lib/types";
import { api } from "@/lib/client/api";
import { PageHeader, PageShell } from "@/components/page-header";
import { ConnectorIcon } from "@/components/brand";
import { useToast } from "@/components/toast";
import { cn, timeAgo } from "@/lib/utils";

const PLACEHOLDER = "•••• saved";

interface SanitizedConnector extends Omit<Connector, "config"> {
  config: Record<string, string>;
}

export default function ConnectorsPage() {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { data, refresh, loading } = useResource<{ connectors: SanitizedConnector[] }>("/api/connectors");
  const [editing, setEditing] = useState<{ def: ConnectorDefinition; connector?: SanitizedConnector } | null>(null);

  const connectors = data?.connectors ?? [];
  const byType = useMemo(() => {
    const map = new Map<ConnectorType, SanitizedConnector[]>();
    for (const c of connectors) {
      map.set(c.type, [...(map.get(c.type) || []), c]);
    }
    return map;
  }, [connectors]);

  const connectedCount = connectors.filter((c) => c.status === "connected").length;

  return (
    <PageShell wide>
      <PageHeader
        icon={<Plug className="size-4" />}
        title={t("connectorsTitle")}
        subtitle={t("connectorsSub")}
        actions={
          <>
            <button onClick={() => refresh()} className="btn !py-1.5 !text-[11.5px]">
              <RefreshCw className={cn("size-3.5", loading && "animate-spin")} /> {t("refresh")}
            </button>
            <button
              onClick={() => setEditing({ def: CONNECTORS.find((c) => c.type === "mcp")! })}
              className="btn btn-primary !py-1.5 !text-[11.5px]"
            >
              <Plus className="size-3.5" /> {t("addMcp")}
            </button>
          </>
        }
      />

      <div className="mb-5 flex flex-wrap items-center gap-2 rounded-xl border border-emerald-500/15 bg-emerald-500/[0.04] px-3 py-2 text-[11px] text-emerald-200/80">
        <ShieldCheck className="size-3.5 shrink-0" />
        {locale === "fa"
          ? `${connectedCount} اتصال فعال — توکن‌ها با AES-256-GCM سمت سرور رمزنگاری می‌شوند و هرگز به مرورگر یا مدل ارسال نمی‌شوند.`
          : `${connectedCount} live connection${connectedCount === 1 ? "" : "s"} — tokens are AES-256-GCM encrypted server-side and never exposed to the browser or the model.`}
      </div>

      <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
        {CONNECTORS.map((def) => {
          const list = byType.get(def.type) ?? [];
          const primary = list[0];
          const ok = primary?.status === "connected";
          return (
            <div key={def.type} className="flex flex-col rounded-2xl border border-white/[0.07] bg-white/[0.015] p-4 transition-colors hover:border-white/[0.13]">
              <div className="flex items-start justify-between gap-2">
                <div className="flex items-center gap-2.5">
                  <span
                    className="grid size-9 place-items-center rounded-xl border border-white/10"
                    style={{ backgroundColor: `${def.color}14`, color: def.color }}
                  >
                    <ConnectorIcon type={def.type} />
                  </span>
                  <div>
                    <h3 className="text-[13px] font-medium text-ink-100">{def.name}</h3>
                    <p className="text-[10.5px] text-ink-400">{def.tagline}</p>
                  </div>
                </div>
                <span
                  className={cn(
                    "flex shrink-0 items-center gap-1 rounded-full px-1.5 py-0.5 text-[9px]",
                    ok
                      ? "bg-emerald-500/10 text-emerald-300"
                      : primary?.status === "error"
                        ? "bg-rose-500/10 text-rose-300"
                        : "bg-white/[0.05] text-ink-400"
                  )}
                >
                  <span className={cn("size-1 rounded-full", ok ? "bg-emerald-400" : primary?.status === "error" ? "bg-rose-400" : "bg-white/30")} />
                  {ok ? t("connected") : primary?.status === "error" ? "error" : t("unverified")}
                </span>
              </div>

              <div className="mt-3 flex flex-wrap gap-1">
                {def.capabilities.slice(0, 3).map((cap) => (
                  <span key={cap} className="chip !py-0.5 !text-[9px]">{cap}</span>
                ))}
                {def.capabilities.length > 3 && <span className="chip !py-0.5 !text-[9px]">+{def.capabilities.length - 3}</span>}
              </div>

              {primary && (
                <div className="mt-2.5 rounded-lg border border-white/[0.05] bg-black/20 px-2 py-1.5 text-[9.5px] text-ink-400">
                  <p className="truncate">{primary.name}</p>
                  <p className="mt-0.5 flex items-center gap-2">
                    {primary.lastCheck ? <span>{t("lastRun")}: {timeAgo(primary.lastCheck, locale)}</span> : null}
                    {typeof primary.meta?.tools === "number" && <span>· {String(primary.meta.tools)} {t("toolsAvailable")}</span>}
                  </p>
                  {primary.lastError && <p className="mt-1 line-clamp-2 text-rose-300/80">{primary.lastError}</p>}
                </div>
              )}

              <div className="mt-3 flex items-center gap-2 border-t border-white/[0.05] pt-3">
                <a href={def.docs} target="_blank" rel="noreferrer" className="flex items-center gap-1 text-[9.5px] text-ink-400 hover:text-ink-200">
                  <ExternalLink className="size-2.5" /> {locale === "fa" ? "توکن بسازید" : "Get token"}
                </a>
                <button
                  onClick={() => setEditing({ def, connector: primary })}
                  className={cn("ms-auto flex items-center gap-1 rounded-lg px-2 py-1 text-[10.5px] transition-colors", ok ? "text-ink-300 hover:bg-white/[0.06]" : "text-violet-300 hover:bg-violet-500/10")}
                >
                  {ok ? t("manage") : t("connect")} <ChevronRight className="size-3 rtl:rotate-180" />
                </button>
              </div>

              {list.length > 1 && (
                <div className="mt-1 flex flex-wrap gap-1">
                  {list.slice(1).map((c) => (
                    <button key={c.id} onClick={() => setEditing({ def, connector: c })} className="chip !py-0.5 !text-[9px] hover:text-ink-100">
                      {c.name} · {c.status}
                    </button>
                  ))}
                </div>
              )}
            </div>
          );
        })}
      </div>

      {editing && (
        <ConnectorModal
          def={editing.def}
          existing={editing.connector}
          onClose={() => setEditing(null)}
          onSaved={async () => {
            await refresh();
            setEditing(null);
          }}
          onDelete={async () => {
            if (!editing.connector) return;
            try {
              await api(`/api/connectors?id=${editing.connector.id}`, { method: "DELETE" });
              await refresh();
              setEditing(null);
              toast(t("disconnected"), "success");
            } catch (err) {
              toast((err as Error).message, "error");
            }
          }}
        />
      )}
    </PageShell>
  );
}

function ConnectorModal({
  def,
  existing,
  onClose,
  onSaved,
  onDelete,
}: {
  def: ConnectorDefinition;
  existing?: SanitizedConnector;
  onClose: () => void;
  onSaved: () => void;
  onDelete: () => void;
}) {
  const { t, locale } = useI18n();
  const toast = useToast();
  const [form, setForm] = useState<Record<string, string>>({ ...(existing?.config || {}) });
  const [name, setName] = useState(existing?.name && existing.name !== def.name ? existing.name : "");
  const [testing, setTesting] = useState(false);
  const [saving, setSaving] = useState(false);
  const [result, setResult] = useState<{ ok: boolean; summary: string } | null>(null);
  const [mcpTools, setMcpTools] = useState<string[]>(
    Array.isArray(existing?.meta?.toolNames) ? (existing?.meta?.toolNames as string[]) : []
  );

  const payload = () => {
    const out: Record<string, string> = {};
    for (const field of def.fields) {
      const raw = form[field.key];
      if (raw === undefined) continue;
      if (field.secret && !raw) {
        out[field.key] = existing?.config?.[field.key] ? PLACEHOLDER : "";
      } else {
        out[field.key] = raw;
      }
    }
    if (existing) for (const [k, v] of Object.entries(existing.config)) if (!(k in out)) out[k] = v;
    return out;
  };

  const verify = async () => {
    setTesting(true);
    setResult(null);
    try {
      const res = await api<{ ok: boolean; summary: string }>("/api/connectors", {
        method: "POST",
        body: JSON.stringify({ type: def.type, config: payload(), action: "verify" }),
      });
      setResult({ ok: res.ok, summary: res.summary });
    } catch (err) {
      setResult({ ok: false, summary: (err as Error).message });
    } finally {
      setTesting(false);
    }
  };

  const save = async () => {
    setSaving(true);
    try {
      const res = await api<{ ok: boolean; summary: string; connector: SanitizedConnector }>("/api/connectors", {
        method: "POST",
        body: JSON.stringify({ type: def.type, name: name || undefined, config: payload(), id: existing?.id }),
      });
      setResult({ ok: res.ok, summary: res.summary });
      if (res.ok) {
        toast(`${def.name}: ${res.summary}`, "success");
        if (def.type === "mcp") {
          try {
            const detail = await api<{ tools: { name: string }[] }>(`/api/connectors?id=${res.connector.id}`);
            setMcpTools(detail.tools.map((x) => x.name));
          } catch {
            /* optional */
          }
        }
        setTimeout(onSaved, 500);
      } else {
        toast(res.summary || "Verification failed", "error");
      }
    } catch (err) {
      setResult({ ok: false, summary: (err as Error).message });
      toast((err as Error).message, "error");
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="fixed inset-0 z-[70] grid place-items-center overflow-y-auto bg-black/60 p-4 backdrop-blur-sm" onClick={onClose}>
      <div className="my-8 w-full max-w-lg rounded-2xl border border-white/10 bg-[#0c0c14] p-5 fade-up" onClick={(e) => e.stopPropagation()}>
        <div className="flex items-start justify-between">
          <div className="flex items-center gap-2.5">
            <span className="grid size-9 place-items-center rounded-xl border border-white/10" style={{ backgroundColor: `${def.color}14`, color: def.color }}>
              <ConnectorIcon type={def.type} />
            </span>
            <div>
              <h3 className="text-[14px] font-medium text-ink-100">{def.name}</h3>
              <p className="text-[10.5px] text-ink-400">{def.tagline}</p>
            </div>
          </div>
          <button onClick={onClose} className="text-ink-400 hover:text-ink-100"><X className="size-4" /></button>
        </div>

        <div className="mt-4 flex flex-col gap-2.5">
          <div>
            <label className="mb-1 block text-[10px] uppercase tracking-wide text-ink-400">{locale === "fa" ? "نام نمایشی" : "Display name"} <span className="text-ink-400/50">({t("optional")})</span></label>
            <input value={name} onChange={(e) => setName(e.target.value)} placeholder={def.name} className="input" />
          </div>
          {def.fields.map((field) => {
            const isSaved = form[field.key] === PLACEHOLDER;
            return (
              <div key={field.key}>
                <label className="mb-1 flex items-center gap-1 text-[10px] uppercase tracking-wide text-ink-400">
                  {field.label}
                  {!field.optional && <span className="text-rose-400/70">*</span>}
                  {field.secret && <Lock className="size-2.5 text-ink-400/60" />}
                </label>
                <input
                  type={field.secret ? "password" : "text"}
                  value={isSaved ? "" : form[field.key] || ""}
                  onChange={(e) => setForm((f) => ({ ...f, [field.key]: e.target.value }))}
                  placeholder={isSaved ? "•••••••• saved — leave blank to keep" : field.placeholder}
                  className="input font-mono !text-[11.5px]"
                  autoComplete="off"
                  spellCheck={false}
                />
                {field.hint && <p className="mt-0.5 text-[9.5px] text-ink-400/70">{field.hint}</p>}
              </div>
            );
          })}
        </div>

        {result && (
          <div className={cn("mt-3 flex items-start gap-2 rounded-lg border px-2.5 py-2 text-[11px] leading-relaxed", result.ok ? "border-emerald-500/25 bg-emerald-500/[0.06] text-emerald-200" : "border-rose-500/25 bg-rose-500/[0.06] text-rose-200")}>
            {result.ok ? <CheckCircle2 className="mt-0.5 size-3.5 shrink-0" /> : <AlertCircle className="mt-0.5 size-3.5 shrink-0" />}
            <span>{result.summary}</span>
          </div>
        )}

        {!!mcpTools.length && (
          <div className="mt-3 rounded-lg border border-white/[0.07] bg-white/[0.02] p-2.5">
            <p className="mb-1.5 text-[10px] uppercase tracking-wide text-ink-400">{t("mcpTools")} · {mcpTools.length}</p>
            <div className="flex flex-wrap gap-1">
              {mcpTools.slice(0, 18).map((tool) => (
                <span key={tool} className="chip !py-0.5 font-mono !text-[9px]">{tool}</span>
              ))}
            </div>
          </div>
        )}

        <div className="mt-4 flex items-center gap-2">
          {existing && (
            <button onClick={onDelete} className="flex items-center gap-1 rounded-lg px-1.5 py-1.5 text-[10.5px] text-ink-400 hover:bg-rose-500/10 hover:text-rose-300">
              <Trash2 className="size-3" /> {t("disconnect")}
            </button>
          )}
          <div className="ms-auto flex items-center gap-2">
            <button onClick={() => void verify()} disabled={testing} className="btn !text-[11.5px]">
              {testing ? <Loader2 className="size-3.5 animate-spin" /> : <Check className="size-3.5" />} {t("test")}
            </button>
            <button onClick={() => void save()} disabled={saving} className="btn btn-primary !text-[11.5px]">
              {saving ? <Loader2 className="size-3.5 animate-spin" /> : <ShieldCheck className="size-3.5" />}
              {saving ? t("loading") : t("connect")}
            </button>
          </div>
        </div>
        <p className="mt-2.5 text-[9px] leading-relaxed text-ink-400/60">
          {locale === "fa"
            ? "تست، توکن را مستقیماً به API سرویس می‌فرستد؛ ذخیره‌سازی فقط پس از تأیید انجام می‌شود."
            : "Verify calls the service API directly; credentials are only persisted after a successful check."}
        </p>
      </div>
    </div>
  );
}
