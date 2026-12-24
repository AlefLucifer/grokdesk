"use client";

import { useEffect, useMemo, useState } from "react";
import {
  FileCode2,
  FilePlus2,
  FolderOpen,
  Image as ImageIcon,
  Music2,
  RefreshCw,
  Search,
  Trash2,
  X,
} from "lucide-react";
import { useResource } from "@/lib/client/hooks";
import { useI18n } from "@/lib/i18n";
import type { WorkspaceFile } from "@/lib/types";
import { api } from "@/lib/client/api";
import { PageHeader, PageShell } from "@/components/page-header";
import { FilePreview } from "@/components/file-preview";
import { useToast } from "@/components/toast";
import { cn, formatBytes, timeAgo } from "@/lib/utils";

export default function WorkspacePage() {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { data, refresh, loading } = useResource<{ files: WorkspaceFile[] }>("/api/workspace");
  const [selected, setSelected] = useState<string | null>(null);
  const [query, setQuery] = useState("");
  const [creating, setCreating] = useState(false);
  const [newName, setNewName] = useState("");

  const files = useMemo(() => {
    const list = data?.files ?? [];
    const q = query.trim().toLowerCase();
    return q ? list.filter((f) => f.path.toLowerCase().includes(q)) : list;
  }, [data, query]);

  useEffect(() => {
    if (!selected && files.length) setSelected(files[0].path);
  }, [files, selected]);

  const active = files.find((f) => f.path === selected) ?? null;
  const { data: fileData, refresh: refreshFile } = useResource<{ file: WorkspaceFile }>(
    selected ? `/api/workspace?path=${encodeURIComponent(selected)}` : null
  );
  const content = fileData?.file?.content ?? active?.content ?? "";

  const createFile = async () => {
    const name = newName.trim();
    if (!name) return;
    try {
      await api("/api/workspace", {
        method: "POST",
        body: JSON.stringify({ path: name, content: name.endsWith(".html") ? "<!doctype html>\n<html>\n  <body>\n    <h1>Hello</h1>\n  </body>\n</html>\n" : "" }),
      });
      setCreating(false);
      setNewName("");
      await refresh();
      setSelected(name);
      toast(t("saved"), "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const remove = async (path: string) => {
    try {
      await api(`/api/workspace?path=${encodeURIComponent(path)}`, { method: "DELETE" });
      if (selected === path) setSelected(null);
      await refresh();
      toast(t("deleted"), "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const total = (data?.files ?? []).reduce((n, f) => n + f.size, 0);

  return (
    <PageShell wide>
      <PageHeader
        icon={<FolderOpen className="size-4" />}
        title={t("workspaceTitle")}
        subtitle={t("workspaceSub")}
        actions={
          <>
            <button onClick={() => refresh()} className="btn !py-1.5 !text-[11.5px]">
              <RefreshCw className={cn("size-3.5", loading && "animate-spin")} /> {t("refresh")}
            </button>
            <button onClick={() => setCreating(true)} className="btn btn-primary !py-1.5 !text-[11.5px]">
              <FilePlus2 className="size-3.5" /> {t("newFile")}
            </button>
          </>
        }
      />

      <div className="grid h-[calc(100dvh-190px)] min-h-[520px] gap-4 lg:grid-cols-[340px_minmax(0,1fr)]">
        <div className="panel flex min-h-0 flex-col overflow-hidden rounded-2xl">
          <div className="flex items-center gap-2 border-b border-white/[0.06] px-2.5 py-2">
            <div className="relative flex-1">
              <Search className="pointer-events-none absolute start-2 top-1/2 size-3.5 -translate-y-1/2 text-ink-400" />
              <input
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder={`${t("search")}…`}
                className="h-8 w-full rounded-lg border border-white/[0.07] bg-white/[0.03] ps-8 pe-2 text-[11.5px] text-ink-200 outline-none focus:border-violet-400/30"
              />
            </div>
            <span className="rounded-md bg-white/[0.04] px-1.5 py-0.5 text-[10px] text-ink-400">{formatBytes(total)}</span>
          </div>
          <div className="scroll min-h-0 flex-1 overflow-y-auto p-1.5">
            {!files.length && (
              <div className="px-4 py-12 text-center">
                <FolderOpen className="mx-auto mb-3 size-7 text-ink-400/40" />
                <p className="text-[12px] text-ink-300">{t("empty")}</p>
                <p className="mt-1 text-[10.5px] leading-relaxed text-ink-400">
                  {locale === "fa" ? "ایجنت فایل‌ها را اینجا می‌سازد — یا خودتان فایل جدید بسازید." : "The agent writes files here — or create one yourself."}
                </p>
              </div>
            )}
            {files.map((f) => (
              <div
                key={f.path}
                onClick={() => setSelected(f.path)}
                className={cn(
                  "group flex cursor-pointer items-center gap-2.5 rounded-lg px-2 py-2 transition-colors",
                  selected === f.path ? "bg-violet-500/12" : "hover:bg-white/[0.04]"
                )}
              >
                <span className="grid size-7 shrink-0 place-items-center rounded-lg bg-white/[0.04]">
                  {f.kind === "image" || f.kind === "svg" ? (
                    <ImageIcon className="size-3.5 text-cyan-300" />
                  ) : f.kind === "video" ? (
                    <Music2 className="size-3.5 text-rose-300" />
                  ) : (
                    <FileCode2 className="size-3.5 text-violet-300" />
                  )}
                </span>
                <div className="min-w-0 flex-1">
                  <p className="truncate font-mono text-[11.5px] text-ink-200">{f.path}</p>
                  <p className="text-[9.5px] text-ink-400">
                    {formatBytes(f.size)} · {timeAgo(f.updatedAt, locale)} · {f.source || "user"}
                  </p>
                </div>
                <button
                  onClick={(e) => {
                    e.stopPropagation();
                    void remove(f.path);
                  }}
                  className="grid size-6 place-items-center rounded text-ink-400 opacity-0 transition-opacity hover:bg-rose-500/15 hover:text-rose-300 group-hover:opacity-100"
                  aria-label={t("delete")}
                >
                  <Trash2 className="size-3" />
                </button>
              </div>
            ))}
          </div>
        </div>

        <div className="panel min-h-0 overflow-hidden rounded-2xl">
          {active ? (
            <FilePreview
              key={active.path}
              file={active}
              content={content}
              onSaved={() => {
                void refresh();
                void refreshFile();
              }}
            />
          ) : (
            <div className="grid h-full place-items-center">
              <div className="text-center">
                <FolderOpen className="mx-auto mb-2 size-8 text-ink-400/30" />
                <p className="text-[12px] text-ink-400">{locale === "fa" ? "یک فایل را انتخاب کنید" : "Select a file to preview"}</p>
              </div>
            </div>
          )}
        </div>
      </div>

      {creating && (
        <div className="fixed inset-0 z-[70] grid place-items-center bg-black/60 p-4 backdrop-blur-sm" onClick={() => setCreating(false)}>
          <div className="w-full max-w-sm rounded-2xl border border-white/10 bg-[#0c0c14] p-5 fade-up" onClick={(e) => e.stopPropagation()}>
            <div className="mb-3 flex items-center justify-between">
              <h3 className="text-[14px] font-medium text-ink-100">{t("newFile")}</h3>
              <button onClick={() => setCreating(false)} className="text-ink-400 hover:text-ink-100"><X className="size-4" /></button>
            </div>
            <label className="mb-1 block text-[10.5px] uppercase tracking-wide text-ink-400">{t("fileName")}</label>
            <input
              autoFocus
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              onKeyDown={(e) => e.key === "Enter" && void createFile()}
              placeholder="notes.md"
              className="input"
            />
            <div className="mt-2 flex flex-wrap gap-1.5">
              {["notes.md", "index.html", "app.jsx", "data.csv", "poster.svg"].map((n) => (
                <button key={n} onClick={() => setNewName(n)} className="chip hover:border-violet-400/40 hover:text-ink-200">{n}</button>
              ))}
            </div>
            <div className="mt-4 flex justify-end gap-2">
              <button onClick={() => setCreating(false)} className="btn">{t("cancel")}</button>
              <button onClick={() => void createFile()} className="btn btn-primary">{t("create")}</button>
            </div>
          </div>
        </div>
      )}
    </PageShell>
  );
}
