"use client";

import { useEffect, useState } from "react";
import {
  AlertCircle,
  Check,
  CheckCircle2,
  ChevronDown,
  Circle,
  Copy,
  FileCode2,
  FileText,
  Image as ImageIcon,
  Loader2,
  Pencil,
  RefreshCw,
  Sparkles,
  Volume2,
  Wrench,
  XCircle,
  Zap,
} from "lucide-react";
import type { ChatMessage, ToolCall, ToolResult } from "@/lib/types";
import { Markdown } from "@/components/markdown";
import { useI18n } from "@/lib/i18n";
import { cn, copyText, cxNumber } from "@/lib/utils";
import { speak } from "@/lib/client/speech";
import { isImagePath, workspaceObjectUrl } from "@/lib/client/media";

export interface DisplayMessage extends Omit<ChatMessage, "files"> {
  streaming?: boolean;
  tools?: { call: ToolCall; result?: ToolResult; running?: boolean }[];
  plan?: { title: string; status: string }[];
  files?: { path: string; kind: string }[];
}

export function MessageView({
  message,
  onRegenerate,
  onEdit,
  onOpenFile,
  isLast,
}: {
  message: DisplayMessage;
  onRegenerate?: () => void;
  onEdit?: () => void;
  onOpenFile?: (path: string) => void;
  isLast?: boolean;
}) {
  const { t, locale } = useI18n();
  const [copied, setCopied] = useState(false);

  const copy = async () => {
    await copyText(message.content);
    setCopied(true);
    setTimeout(() => setCopied(false), 1500);
  };

  if (message.role === "user") {
    return (
      <div className="group flex flex-col items-end gap-1.5 fade-up">
        {!!message.attachments?.length && (
          <div className="flex max-w-[85%] flex-wrap justify-end gap-2">
            {message.attachments.map((a) =>
              a.dataUrl && a.mime.startsWith("image/") ? (
                <img key={a.id} src={a.dataUrl} alt={a.name} className="max-h-44 rounded-xl border border-white/10 object-cover" />
              ) : (
                <span key={a.id} className="chip max-w-[240px]">
                  <FileText className="size-3" />
                  <span className="truncate">{a.name}</span>
                </span>
              )
            )}
          </div>
        )}
        {message.content && (
          <div className="max-w-[85%] rounded-2xl rounded-ee-md border border-white/[0.08] bg-white/[0.055] px-4 py-2.5 text-[14px] leading-relaxed text-ink-100 whitespace-pre-wrap" dir="auto">
            {message.content}
          </div>
        )}
        <div className="flex items-center gap-1 opacity-0 transition-opacity group-hover:opacity-100">
          <button onClick={copy} className="rounded p-1 text-ink-400 hover:bg-white/5 hover:text-ink-100" aria-label={t("copy")}>
            {copied ? <Check className="size-3" /> : <Copy className="size-3" />}
          </button>
          {onEdit && (
            <button onClick={onEdit} className="rounded p-1 text-ink-400 hover:bg-white/5 hover:text-ink-100" aria-label={t("edit")}>
              <Pencil className="size-3" />
            </button>
          )}
        </div>
      </div>
    );
  }

  const tools: { call: ToolCall; result?: ToolResult; running?: boolean }[] =
    message.tools ||
    (message.toolCalls || []).map((call) => ({
      call,
      result: (message.toolResults || []).find((r) => r.id === call.id),
    }));
  const hasBody = message.content || message.streaming || message.reasoning || tools.length || message.plan?.length;
  const mediaFiles = (message.files || []).filter((f) => f.kind === "image" || f.kind === "svg" || isImagePath(f.path));
  const otherFiles = (message.files || []).filter((f) => !mediaFiles.includes(f));

  return (
    <div className="group flex gap-3 fade-up">
      <div className="mt-0.5 grid size-7 shrink-0 place-items-center rounded-lg bg-gradient-to-br from-violet-500/25 to-cyan-400/15 ring-1 ring-white/10">
        <Sparkles className="size-3.5 text-violet-200" />
      </div>
      <div className="min-w-0 flex-1">
        <div className="mb-1.5 flex flex-wrap items-center gap-2 text-[11px] text-ink-400">
          <span className="font-medium tracking-[0.1em] text-ink-300">DARLI AI</span>
          {message.model && (
            <span className="rounded-md border border-white/[0.07] bg-white/[0.03] px-1.5 py-0.5 font-mono text-[9.5px] text-ink-300">
              {message.model}
            </span>
          )}
          {message.steps && message.steps > 1 && <span>{message.steps} steps</span>}
          {message.streaming && (
            <span className="flex items-center gap-1 text-violet-300">
              <span className="size-1 animate-pulse rounded-full bg-violet-400" /> {t("agentRunning")}
            </span>
          )}
        </div>

        {message.reasoning && <Reasoning text={message.reasoning} streaming={message.streaming && !message.content} label={t("reasoning")} />}
        {!!message.plan?.length && <PlanCard steps={message.plan} />}
        {!!tools.length && (
          <div className="mb-2 flex flex-col gap-1.5">
            {tools.map(({ call, result, running }) => (
              <ToolCard key={call.id} call={call} result={result} running={running} />
            ))}
          </div>
        )}

        {message.content ? (
          <div className="relative">
            <Markdown content={message.content} />
            {message.streaming && <span className="caret" />}
          </div>
        ) : message.streaming && !message.reasoning && !tools.length ? (
          <TypingDots />
        ) : null}

        {!!mediaFiles.length && (
          <div className="mt-3 flex flex-wrap gap-2">
            {mediaFiles.map((f) => (
              <WorkspaceImage key={f.path} path={f.path} onOpen={() => onOpenFile?.(f.path)} />
            ))}
          </div>
        )}

        {!!otherFiles.length && (
          <div className="mt-3 flex flex-wrap gap-2">
            {otherFiles.map((f) => (
              <button
                key={f.path}
                onClick={() => onOpenFile?.(f.path)}
                className="group/file flex items-center gap-2 rounded-lg border border-white/10 bg-white/[0.03] px-2.5 py-1.5 text-[11.5px] text-ink-200 transition-colors hover:border-violet-400/40 hover:bg-violet-500/10"
              >
                {f.kind === "image" || f.kind === "svg" ? (
                  <ImageIcon className="size-3.5 text-cyan-300" />
                ) : f.kind === "video" ? (
                  <Zap className="size-3.5 text-rose-300" />
                ) : (
                  <FileCode2 className="size-3.5 text-violet-300" />
                )}
                <span className="max-w-[220px] truncate font-mono">{f.path}</span>
                <span className="text-[9.5px] uppercase text-ink-400">{f.kind}</span>
              </button>
            ))}
          </div>
        )}

        {message.error && (
          <div className="mt-2 flex items-start gap-2 rounded-xl border border-rose-500/25 bg-rose-950/30 px-3 py-2.5 text-[12.5px] text-rose-200">
            <AlertCircle className="mt-0.5 size-4 shrink-0" />
            <div>
              <p className="font-medium">{t("errorTitle")}</p>
              <p className="mt-0.5 text-rose-200/80">{message.error}</p>
            </div>
          </div>
        )}

        {hasBody && !message.streaming && (
          <div className="mt-2 flex flex-wrap items-center gap-0.5">
            <IconAction onClick={copy} label={t("copy")}>
              {copied ? <Check className="size-3.5 text-emerald-400" /> : <Copy className="size-3.5" />}
            </IconAction>
            {message.content && (
              <IconAction onClick={() => speak(message.content, locale)} label="Read aloud">
                <Volume2 className="size-3.5" />
              </IconAction>
            )}
            {isLast && onRegenerate && (
              <IconAction onClick={onRegenerate} label={t("regenerate")}>
                <RefreshCw className="size-3.5" />
              </IconAction>
            )}
            {message.usage && (
              <span className="ms-2 text-[10px] text-ink-400/80" title="Provider-reported usage for every model call in this reply">
                {cxNumber(message.usage.totalTokens)} tokens
                <span className="text-ink-500"> · {cxNumber(message.usage.promptTokens)} in / {cxNumber(message.usage.completionTokens)} out</span>
                {message.usage.savedTokens ? <span className="text-emerald-400/80"> · −{cxNumber(message.usage.savedTokens)} saved</span> : null}
              </span>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

function IconAction({ children, onClick, label }: { children: React.ReactNode; onClick: () => void; label: string }) {
  return (
    <button onClick={onClick} title={label} aria-label={label} className="rounded-md p-1.5 text-ink-400 transition-colors hover:bg-white/[0.06] hover:text-ink-100">
      {children}
    </button>
  );
}

function WorkspaceImage({ path, onOpen }: { path: string; onOpen?: () => void }) {
  const [src, setSrc] = useState("");
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    let objectUrl = "";
    workspaceObjectUrl(path, controller.signal)
      .then((url) => {
        objectUrl = url;
        setSrc(url);
      })
      .catch((err) => {
        if ((err as Error).name !== "AbortError") setFailed(true);
      });
    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [path]);

  return (
    <button
      onClick={onOpen}
      className="group/media relative max-w-full overflow-hidden rounded-xl border border-white/[0.1] bg-white/[0.03] text-start transition-colors hover:border-violet-400/40"
      title={path}
    >
      {src && !failed ? (
        <img
          src={src}
          alt={path}
          loading="lazy"
          onError={() => setFailed(true)}
          className="max-h-[420px] w-auto max-w-full object-contain"
        />
      ) : failed ? (
        <div className="flex h-24 w-52 flex-col items-center justify-center gap-1 px-3 text-center">
          <ImageIcon className="size-4 text-amber-300/80" />
          <span className="text-[9.5px] text-ink-300">{path.split("/").pop()}</span>
          <span className="text-[8.5px] text-ink-500">Preview unavailable — open the file</span>
        </div>
      ) : (
        <div className="grid h-40 w-52 place-items-center">
          <Loader2 className="size-5 animate-spin text-violet-300/70" />
        </div>
      )}
      <span className="absolute inset-x-0 bottom-0 truncate bg-gradient-to-t from-black/85 to-transparent px-2.5 pb-1.5 pt-6 font-mono text-[9.5px] text-ink-300 opacity-0 transition-opacity group-hover/media:opacity-100">
        {path}
      </span>
    </button>
  );
}

function TypingDots() {
  return (
    <div className="flex items-center gap-1 py-1.5">
      {[0, 1, 2].map((i) => (
        <span
          key={i}
          className="size-1.5 animate-bounce rounded-full bg-violet-400/70"
          style={{ animationDelay: `${i * 0.12}s`, animationDuration: "1s" }}
        />
      ))}
    </div>
  );
}

export function Reasoning({ text, streaming, label }: { text: string; streaming?: boolean; label: string }) {
  const [open, setOpen] = useState(false);
  return (
    <div className="mb-2 overflow-hidden rounded-xl border border-white/[0.07] bg-white/[0.02]">
      <button onClick={() => setOpen((v) => !v)} className="flex w-full items-center gap-2 px-2.5 py-1.5 text-[11px] text-ink-400 hover:bg-white/[0.03]">
        {streaming ? <Loader2 className="size-3 animate-spin text-violet-300" /> : <Sparkles className="size-3 text-violet-300/70" />}
        <span>{label}</span>
        <span className="text-ink-400/60">· {text.length} chars</span>
        <ChevronDown className={cn("ms-auto size-3 transition-transform", open && "rotate-180")} />
      </button>
      {open && <div className="max-h-64 overflow-y-auto whitespace-pre-wrap border-t border-white/[0.06] px-3 py-2.5 text-[11.5px] leading-relaxed text-ink-400">{text}</div>}
    </div>
  );
}

export function PlanCard({ steps }: { steps: { title: string; status: string }[] }) {
  if (!steps.length) return null;
  return (
    <div className="mb-2 rounded-xl border border-white/[0.07] bg-white/[0.02] px-3 py-2">
      <p className="mb-1.5 text-[10px] font-medium uppercase tracking-[0.14em] text-ink-400">Plan</p>
      <ol className="flex flex-col gap-1">
        {steps.map((s, i) => (
          <li key={i} className="flex items-center gap-2 text-[11.5px] text-ink-300">
            {s.status === "done" ? (
              <CheckCircle2 className="size-3.5 text-emerald-400" />
            ) : s.status === "active" ? (
              <Loader2 className="size-3.5 animate-spin text-violet-300" />
            ) : (
              <Circle className="size-3.5 text-ink-400/50" />
            )}
            <span className={cn(s.status === "done" && "text-ink-400 line-through decoration-white/20")}>{s.title}</span>
          </li>
        ))}
      </ol>
    </div>
  );
}

export function ToolCard({ call, result, running }: { call: ToolCall; result?: ToolResult; running?: boolean }) {
  const [open, setOpen] = useState(false);
  const ok = result?.ok;
  return (
    <div className="overflow-hidden rounded-lg border border-white/[0.07] bg-[#0b0b12]">
      <button onClick={() => setOpen((v) => !v)} className="flex w-full items-center gap-2 px-2.5 py-1.5 text-start text-[11px] hover:bg-white/[0.03]">
        <Wrench className="size-3 text-ink-400" />
        <span className="font-mono text-[11px] text-ink-200">{call.name}</span>
        {result ? (
          ok ? (
            <span className="flex items-center gap-1 text-[10px] text-emerald-400">
              <CheckCircle2 className="size-3" /> done
            </span>
          ) : (
            <span className="flex items-center gap-1 text-[10px] text-rose-400">
              <XCircle className="size-3" /> failed
            </span>
          )
        ) : (
          <span className="flex items-center gap-1 text-[10px] text-violet-300">
            <Loader2 className="size-3 animate-spin" /> running
          </span>
        )}
        {result?.elapsedMs !== undefined && <span className="text-[9.5px] text-ink-400/70">{result.elapsedMs}ms</span>}
        <ChevronDown className={cn("ms-auto size-3 text-ink-400 transition-transform", open && "rotate-180")} />
      </button>
      {open && (
        <div className="border-t border-white/[0.06] px-2.5 py-2 text-[10.5px]">
          <p className="mb-1 text-ink-400/70">arguments</p>
          <pre className="scroll max-h-40 overflow-auto whitespace-pre-wrap break-all rounded-md bg-black/40 p-2 font-mono text-[10px] text-ink-300">
            {JSON.stringify(call.args, null, 2)}
          </pre>
          {result && (
            <>
              <p className="mb-1 mt-2 text-ink-400/70">result</p>
              <pre className="scroll max-h-64 overflow-auto whitespace-pre-wrap break-words rounded-md bg-black/40 p-2 font-mono text-[10px] text-ink-300">
                {result.content}
              </pre>
            </>
          )}
        </div>
      )}
    </div>
  );
}
