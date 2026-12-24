"use client";

import { useEffect, useMemo, useState } from "react";
import { FolderOpen, Image as ImageIcon, FileCode2, Music2, RefreshCw, Trash2, X, ChevronRight } from "lucide-react";
import { api } from "@/lib/client/api";
import { useResource } from "@/lib/client/hooks";
import { useI18n } from "@/lib/i18n";
import type { WorkspaceFile } from "@/lib/types";
import { cn, formatBytes, timeAgo } from "@/lib/utils";
import { FilePreview } from "./file-preview";
import { useToast } from "./toast";

export function ArtifactPanel({
  open,
  onClose,
  focusPath,
  refreshKey,
}: {
  open: boolean;
  onClose: () => void;
  focusPath?: string | null;
  refreshKey?: number;
}) {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { data, refresh, loading } = useResource<{ files: WorkspaceFile[] }>("/api/workspace");
  const [selected, setSelected] = useState<string | null>(null);

  useEffect(() => {
    if (refreshKey !== undefined) void refresh();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [refreshKey]);

  const files = useMemo(() => data?.files ?? [], [data]);
  const activePath = focusPath || selected || files[0]?.path || null;
  const active = files.find((f) => f.path === activePath);
  const { data: fileData } = useResource<{ file: WorkspaceFile }>(activePath ? `/api/workspace?path=${encodeURIComponent(activePath)}` : null);
  const content = fileData?.file?.content ?? active?.content ?? "";

  const remove = async (path: string) => {
    try {
      await api(`/api/workspace?path=${encodeURIComponent(path)}`, { method: "DELETE" });
      toast(t("deleted"), "success");
      if (selected === path) setSelected(null);
      void refresh();
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  return (
    <>
      <div
        className={cn(
          "fixed inset-0 z-40 bg-black/50 backdrop-blur-sm transition-opacity xl:hidden",
          open ? "opacity-100" : "pointer-events-none opacity-0"
        )}
        onClick={onClose}
      />
      <aside
        className={cn(
          "relative z-50 flex h-full shrink-0 flex-col border-s border-white/[0.07] bg-[#09090f]/95 backdrop-blur-xl transition-[width,opacity] duration-200",
          "fixed inset-y-0 end-0 w-full max-w-[440px] xl:static xl:max-w-none",
          open ? "w-[420px] opacity-100" : "pointer-events-none w-0 overflow-hidden opacity-0"
        )}
      >
        <div className="flex items-center justify-between border-b border-white/[0.07] px-3 py-2.5">
          <div className="flex items-center gap-2">
            <FolderOpen className="size-4 text-violet-300" />
            <span className="text-[12.5px] font-medium text-ink-100">{t("workspaceTitle")}</span>
            <span className="rounded-full bg-white/[0.06] px-1.5 py-0.5 text-[9.5px] text-ink-400">{files.length}</span>
          </div>
          <div className="flex items-center gap-1">
            <button onClick={() => refresh()} className="grid size-7 place-items-center rounded-lg text-ink-400 hover:bg-white/[0.06] hover:text-ink-100" aria-label={t("refresh")}>
              <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
            </button>
            <button onClick={onClose} className="grid size-7 place-items-center rounded-lg text-ink-400 hover:bg-white/[0.06] hover:text-ink-100" aria-label={t("close")}>
              <X className="size-4" />
            </button>
          </div>
        </div>

        <div className="flex min-h-0 flex-1 flex-col">
          <div className="scroll max-h-[38%] shrink-0 overflow-y-auto border-b border-white/[0.06] p-1.5">
            {!files.length && (
              <div className="px-3 py-8 text-center">
                <p className="text-[12px] text-ink-300">{t("empty")}</p>
                <p className="mt-1 text-[10.5px] leading-relaxed text-ink-400">
                  {locale === "fa" ? "از ایجنت بخواهید یک فایل، تصویر یا صحنه ویدیویی بسازد." : "Ask the agent to create a file, image or video scene."}
                </p>
              </div>
            )}
            {files.map((f) => (
              <div
                key={f.path}
                className={cn(
                  "group flex cursor-pointer items-center gap-2 rounded-lg px-2 py-1.5 transition-colors",
                  activePath === f.path ? "bg-violet-500/12" : "hover:bg-white/[0.04]"
                )}
                onClick={() => setSelected(f.path)}
              >
                <span className="grid size-6 shrink-0 place-items-center rounded-md bg-white/[0.04]">
                  {f.kind === "image" || f.kind === "svg" ? (
                    <ImageIcon className="size-3 text-cyan-300" />
                  ) : f.kind === "video" ? (
                    <Music2 className="size-3 text-rose-300" />
                  ) : (
                    <FileCode2 className="size-3 text-violet-300" />
                  )}
                </span>
                <div className="min-w-0 flex-1">
                  <p className="truncate font-mono text-[11px] text-ink-200">{f.path}</p>
                  <p className="text-[9.5px] text-ink-400">
                    {formatBytes(f.size)} · {timeAgo(f.updatedAt, locale)}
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
                <ChevronRight className="size-3 text-ink-400/40" />
              </div>
            ))}
          </div>

          <div className="min-h-0 flex-1">
            {active ? (
              <FilePreview key={active.path} file={active} content={content} onSaved={() => refresh()} />
            ) : (
              <div className="grid h-full place-items-center text-[11.5px] text-ink-400">{t("empty")}</div>
            )}
          </div>
        </div>
      </aside>
    </>
  );
}
