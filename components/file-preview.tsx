"use client";

import { useMemo, useState } from "react";
import { Download, ExternalLink, Pencil, Save, X } from "lucide-react";
import { CodeBlock } from "./markdown";
import { useI18n } from "@/lib/i18n";
import { api, sessionId } from "@/lib/client/api";
import type { WorkspaceFile } from "@/lib/types";
import { useToast } from "./toast";
import { cn } from "@/lib/utils";

export function fileUrl(path: string, raw = true) {
  return `/api/workspace?path=${encodeURIComponent(path)}${raw ? "&raw=1" : ""}&sid=${encodeURIComponent(sessionId())}`;
}

export function FilePreview({
  file,
  content,
  onSaved,
  allowEdit = true,
  compact = false,
}: {
  file: Pick<WorkspaceFile, "path" | "kind" | "language" | "size">;
  content: string;
  onSaved?: (content: string) => void;
  allowEdit?: boolean;
  compact?: boolean;
}) {
  const { t } = useI18n();
  const toast = useToast();
  const [mode, setMode] = useState<"preview" | "code">("preview");
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState(content);

  const isImage = file.kind === "image" || file.kind === "svg" || file.path.endsWith(".svg");
  const isHtml = file.kind === "html" || /\.html?$/.test(file.path);
  const binary = content.startsWith("data:");

  const srcDoc = useMemo(() => {
    if (!isHtml) return "";
    return content;
  }, [content, isHtml]);

  const save = async () => {
    try {
      await api("/api/workspace", {
        method: "POST",
        body: JSON.stringify({ path: file.path, content: draft, kind: file.kind }),
      });
      onSaved?.(draft);
      setEditing(false);
      toast(t("saved"), "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  if (!content && !binary) {
    return <div className="grid h-full place-items-center text-[12px] text-ink-400">{t("loading")}</div>;
  }

  return (
    <div className="flex h-full min-h-0 flex-col">
      <div className="flex items-center justify-between gap-2 border-b border-white/[0.06] px-3 py-2">
        <div className="flex min-w-0 items-center gap-2">
          <span className="hidden rounded-md bg-white/[0.05] px-1.5 py-0.5 text-[9.5px] uppercase tracking-wide text-ink-300 sm:inline">{file.kind}</span>
          <span className="min-w-0 truncate font-mono text-[11px] text-ink-200 max-sm:max-w-[110px]">{file.path}</span>
        </div>
        <div className="flex shrink-0 items-center gap-1">
          {!isImage && (
            <div className="me-1 flex shrink-0 rounded-md border border-white/[0.08] p-0.5">
              <button
                onClick={() => {
                  setMode("preview");
                  setEditing(false);
                }}
                className={cn("rounded px-1.5 py-0.5 text-[10px]", mode === "preview" && !editing ? "bg-white/10 text-ink-100" : "text-ink-400")}
              >
                {t("preview")}
              </button>
              <button
                onClick={() => setMode("code")}
                className={cn("rounded px-1.5 py-0.5 text-[10px]", mode === "code" ? "bg-white/10 text-ink-100" : "text-ink-400")}
              >
                {t("code")}
              </button>
            </div>
          )}
          {allowEdit && !binary && (
            <button
              onClick={() => (editing ? void save() : (setEditing(true), setDraft(content)))}
              className="grid size-6 place-items-center rounded text-ink-400 hover:bg-white/[0.06] hover:text-ink-100"
              aria-label={editing ? t("save") : t("edit")}
            >
              {editing ? <Save className="size-3.5 text-emerald-400" /> : <Pencil className="size-3.5" />}
            </button>
          )}
          {isHtml && (
            <a
              href={fileUrl(file.path)}
              target="_blank"
              rel="noreferrer"
              className="grid size-6 place-items-center rounded text-ink-400 hover:bg-white/[0.06] hover:text-ink-100"
              aria-label={t("open")}
            >
              <ExternalLink className="size-3.5" />
            </a>
          )}
          <a
            href={fileUrl(file.path)}
            download={file.path.split("/").pop()}
            className="grid size-6 place-items-center rounded text-ink-400 hover:bg-white/[0.06] hover:text-ink-100"
            aria-label={t("download")}
          >
            <Download className="size-3.5" />
          </a>
        </div>
      </div>

      <div className={cn("scroll min-h-0 flex-1 overflow-auto", !compact && "p-3")}>
        {editing ? (
          <textarea
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            className="h-full min-h-[320px] w-full resize-none rounded-lg border border-white/10 bg-black/40 p-3 font-mono text-[11.5px] leading-relaxed text-ink-200 outline-none focus:border-violet-400/40"
          />
        ) : isImage ? (
          <div className="grid h-full place-items-center p-3">
            <img src={fileUrl(file.path)} alt={file.path} className="max-h-full max-w-full rounded-lg object-contain shadow-2xl" />
          </div>
        ) : isHtml && mode === "preview" ? (
          <iframe
            title={file.path}
            srcDoc={srcDoc}
            sandbox="allow-scripts allow-same-origin allow-forms allow-modals"
            className="h-full min-h-[360px] w-full rounded-lg border border-white/10 bg-[#050508]"
          />
        ) : (
          <CodeBlock code={content} language={file.language || "text"} />
        )}
      </div>
    </div>
  );
}

export function CloseButton({ onClick }: { onClick: () => void }) {
  return (
    <button onClick={onClick} className="grid size-7 place-items-center rounded-lg text-ink-400 hover:bg-white/[0.06] hover:text-ink-100" aria-label="Close">
      <X className="size-4" />
    </button>
  );
}
