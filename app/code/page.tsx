"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import {
  AlertCircle,
  Check,
  ChevronRight,
  Code2,
  Download,
  ExternalLink,
  FileCode2,
  FilePlus2,
  Files,
  FolderTree,
  Loader2,
  PanelLeft,
  Play,
  RefreshCw,
  Save,
  Search,
  Send,
  Sparkles,
  Square,
  Terminal,
  Trash2,
  X,
} from "lucide-react";
import type { StreamEvent, ToolCall, ToolResult, WorkspaceFile } from "@/lib/types";
import { api, accessHeader, sessionId, streamChat } from "@/lib/client/api";
import { useResource } from "@/lib/client/hooks";
import { usePrefs } from "@/lib/client/store";
import { useI18n } from "@/lib/i18n";
import { useToast } from "@/components/toast";
import { ModelPicker } from "@/components/model-picker";
import { ModePicker } from "@/components/mode-picker";
import { cn, formatBytes, timeAgo, uid } from "@/lib/utils";

interface FileMeta {
  path: string;
  kind: WorkspaceFile["kind"];
  size: number;
  language?: string;
  updatedAt: number;
  content?: string;
}

interface AgentTool {
  call: ToolCall;
  result?: ToolResult;
  running: boolean;
}

interface AgentMsg {
  id: string;
  role: "user" | "assistant";
  content: string;
  reasoning?: string;
  tools?: AgentTool[];
  plan?: { title: string; status: string }[];
  error?: string;
  streaming?: boolean;
}

const SUGGESTIONS = [
  "Explain the selected file and its risks",
  "Add tests for the core logic and run them",
  "Fix the build errors in this project",
  "Polish the UI for mobile and accessibility",
];

export default function CodePage() {
  const { locale, t } = useI18n();
  const toast = useToast();
  const { providerId, model, set } = usePrefs();
  const { data, loading, refresh } = useResource<{ files: FileMeta[] }>("/api/workspace");
  const files = useMemo(() => data?.files ?? [], [data]);
  const [selected, setSelected] = useState<string | null>(null);
  const [content, setContent] = useState("");
  const [savedContent, setSavedContent] = useState("");
  const [loadingFile, setLoadingFile] = useState(false);
  const [saving, setSaving] = useState(false);
  const [query, setQuery] = useState("");
  const [pane, setPane] = useState<"files" | "editor" | "agent">("editor");
  const [showDiff, setShowDiff] = useState(false);
  const [stale, setStale] = useState(false);
  const [consoleOpen, setConsoleOpen] = useState(false);
  const [consoleLines, setConsoleLines] = useState<string[]>(["darli-code ready · workspace mounted"]);
  const [agentMessages, setAgentMessages] = useState<AgentMsg[]>([]);
  const [agentInput, setAgentInput] = useState("");
  const [streaming, setStreaming] = useState(false);
  const [plan, setPlan] = useState<{ title: string; status: string }[]>([]);
  const abortRef = useRef<AbortController | null>(null);
  const agentScrollRef = useRef<HTMLDivElement>(null);
  const gutterRef = useRef<HTMLPreElement>(null);
  const selectedRef = useRef<string | null>(null);

  const dirty = content !== savedContent;
  const selectedMeta = files.find((f) => f.path === selected);
  const isBinary = Boolean(selectedMeta && (selectedMeta.kind === "image" || selectedMeta.kind === "video" || selectedMeta.content?.startsWith("data:")));

  const pushConsole = useCallback((line: string) => {
    setConsoleLines((prev) => [...prev.slice(-80), `${new Date().toLocaleTimeString()}  ${line}`]);
  }, []);

  const openFile = useCallback(
    async (path: string) => {
      if (dirty && !window.confirm(locale === "fa" ? "تغییرات ذخیره نشده‌اند. دور ریخته شوند؟" : "Discard unsaved changes?")) return;
      setLoadingFile(true);
      setSelected(path);
      selectedRef.current = path;
      setStale(false);
      setShowDiff(false);
      try {
        const data = await api<{ file: WorkspaceFile }>(`/api/workspace?path=${encodeURIComponent(path)}`);
        setContent(data.file.content);
        setSavedContent(data.file.content);
        setPane("editor");
      } catch (err) {
        toast((err as Error).message, "error");
      } finally {
        setLoadingFile(false);
      }
    },
    [dirty, locale, toast]
  );

  useEffect(() => {
    const prompt = sessionStorage.getItem("gd.codePrompt");
    if (prompt) {
      setAgentInput(prompt);
      sessionStorage.removeItem("gd.codePrompt");
      setPane("agent");
    }
  }, []);

  useEffect(() => {
    if (!selected && files.length) void openFile(files[0].path);
  }, [files, selected, openFile]);

  useEffect(() => {
    const el = agentScrollRef.current;
    if (el) el.scrollTop = el.scrollHeight;
  }, [agentMessages, plan]);

  const saveFile = useCallback(async () => {
    if (!selected || saving || !dirty) return;
    setSaving(true);
    try {
      await api("/api/workspace", {
        method: "POST",
        body: JSON.stringify({ path: selected, content, kind: selectedMeta?.kind === "svg" ? "svg" : undefined }),
      });
      setSavedContent(content);
      pushConsole(`saved ${selected} · ${formatBytes(new Blob([content]).size)}`);
      void refresh();
      toast(locale === "fa" ? "ذخیره شد" : "Saved", "success");
    } catch (err) {
      toast((err as Error).message, "error");
      pushConsole(`save failed: ${(err as Error).message}`);
    } finally {
      setSaving(false);
    }
  }, [selected, saving, dirty, content, selectedMeta, pushConsole, refresh, toast, locale]);

  useEffect(() => {
    const handler = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "s") {
        event.preventDefault();
        void saveFile();
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [saveFile]);

  const newFile = async () => {
    const path = window.prompt(locale === "fa" ? "مسیر فایل جدید (مثلاً src/app.ts):" : "New file path (e.g. src/app.ts):");
    if (!path?.trim()) return;
    try {
      await api("/api/workspace", { method: "POST", body: JSON.stringify({ path: path.trim(), content: "" }) });
      await refresh();
      await openFile(path.trim());
      pushConsole(`created ${path.trim()}`);
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const deleteFile = async () => {
    if (!selected) return;
    if (!window.confirm(locale === "fa" ? `${selected} حذف شود؟` : `Delete ${selected}?`)) return;
    try {
      await api(`/api/workspace?path=${encodeURIComponent(selected)}`, { method: "DELETE" });
      setSelected(null);
      setContent("");
      setSavedContent("");
      pushConsole(`deleted ${selected}`);
      await refresh();
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const downloadFile = () => {
    if (!selected || isBinary) return;
    const blob = new Blob([content], { type: "text/plain" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = selected.split("/").pop() || "file.txt";
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1500);
  };

  const downloadZip = async () => {
    try {
      const res = await fetch("/api/workspace/zip", { headers: { "x-gd-session": sessionId(), ...accessHeader() }, cache: "no-store" });
      if (!res.ok) throw new Error(`ZIP failed (${res.status})`);
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = "darli-workspace.zip";
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 1500);
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const openPreview = async () => {
    if (!selected) return;
    try {
      const res = await fetch(`/api/workspace?path=${encodeURIComponent(selected)}&raw=1`, {
        headers: { "x-gd-session": sessionId(), ...accessHeader() },
        cache: "no-store",
      });
      if (!res.ok) throw new Error(`Preview failed (${res.status})`);
      const type = res.headers.get("content-type") || "text/plain";
      const blob = new Blob([await res.blob()], { type });
      const url = URL.createObjectURL(blob);
      window.open(url, "_blank", "noopener,noreferrer");
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const reloadSelected = async () => {
    if (!selected) return;
    try {
      const data = await api<{ file: WorkspaceFile }>(`/api/workspace?path=${encodeURIComponent(selected)}`);
      setContent(data.file.content);
      setSavedContent(data.file.content);
      setStale(false);
      toast(locale === "fa" ? "بازخوانی شد" : "Reloaded", "info");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const sendAgent = async (override?: string) => {
    const text = (override ?? agentInput).trim();
    if (!text || streaming) return;
    if (!override) setAgentInput("");
    const user: AgentMsg = { id: uid("cm"), role: "user", content: text };
    const draftId = uid("cm");
    const draft: AgentMsg = { id: draftId, role: "assistant", content: "", tools: [], streaming: true };
    const history = [...agentMessages, user];
    setAgentMessages([...history, draft]);
    setStreaming(true);
    setPlan([]);
    setPane("agent");
    const controller = new AbortController();
    abortRef.current = controller;
    let filesTouched = 0;

    const update = (patch: Partial<AgentMsg>) => {
      setAgentMessages((prev) => prev.map((m) => (m.id === draftId ? { ...m, ...patch } : m)));
    };

    try {
      await streamChat(
        {
          providerId,
          model,
          agentMode: true,
          mode: "code",
          temperature: 0.4,
          messages: [
            ...history
              .filter((m) => m.role === "user" || (m.role === "assistant" && m.content.trim()))
              .map((m) => ({ role: m.role, content: m.content })),
            ...(selected ? [{ role: "user" as const, content: `Open file in the editor: ${selected}` }] : []),
          ],
        },
        {
          signal: controller.signal,
          onEvent: (event: StreamEvent) => {
            if (event.type === "text") {
              setAgentMessages((prev) => prev.map((m) => (m.id === draftId ? { ...m, content: m.content + event.delta } : m)));
            } else if (event.type === "reasoning") {
              setAgentMessages((prev) => prev.map((m) => (m.id === draftId ? { ...m, reasoning: (m.reasoning || "") + event.delta } : m)));
            } else if (event.type === "tool_start") {
              setAgentMessages((prev) =>
                prev.map((m) => (m.id === draftId ? { ...m, tools: [...(m.tools || []), { call: event.call, running: true }] } : m))
              );
              pushConsole(`tool ${event.call.name} ${JSON.stringify(event.call.args).slice(0, 120)}`);
            } else if (event.type === "tool_result") {
              setAgentMessages((prev) =>
                prev.map((m) => {
                  if (m.id !== draftId) return m;
                  const tools = (m.tools || []).map((tool) =>
                    tool.call.id === event.call.id ? { ...tool, result: event.result, running: false } : tool
                  );
                  if (!tools.some((tool) => tool.call.id === event.call.id)) tools.push({ call: event.call, result: event.result, running: false });
                  return { ...m, tools };
                })
              );
              pushConsole(`${event.result.ok ? "✓" : "✗"} ${event.call.name} · ${event.result.content.slice(0, 140).replace(/\n/g, " ")}`);
            } else if (event.type === "plan") {
              setPlan(event.steps);
              setAgentMessages((prev) => prev.map((m) => (m.id === draftId ? { ...m, plan: event.steps } : m)));
            } else if (event.type === "file") {
              filesTouched++;
              pushConsole(`wrote ${event.path}`);
              void refresh();
              if (event.path === selectedRef.current) setStale(true);
            } else if (event.type === "error") {
              setAgentMessages((prev) => prev.map((m) => (m.id === draftId ? { ...m, error: event.message } : m)));
            } else if (event.type === "status" && event.level === "warn") {
              toast(event.message, "info");
            }
          },
        }
      );
      update({ streaming: false });
      if (filesTouched) toast(`${filesTouched} file${filesTouched === 1 ? "" : "s"} updated`, "success");
    } catch (err) {
      if ((err as Error).name !== "AbortError") update({ error: (err as Error).message, streaming: false });
    } finally {
      setStreaming(false);
      setAgentMessages((prev) => prev.map((m) => (m.id === draftId ? { ...m, streaming: false } : m)));
      abortRef.current = null;
    }
  };

  const stop = () => {
    abortRef.current?.abort();
    setStreaming(false);
  };

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return files.filter((f) => !q || f.path.toLowerCase().includes(q));
  }, [files, query]);

  const lineCount = Math.max(1, content.split("\n").length);
  const lineNumbers = useMemo(() => Array.from({ length: Math.min(lineCount, 3000) }, (_, i) => i + 1).join("\n"), [lineCount]);
  const projectLabel = selected?.split("/").slice(0, 2).join("/") || (files[0]?.path?.split("/").slice(0, 2).join("/") ?? "workspace");

  return (
    <div className="flex h-full min-h-0 flex-col bg-[#07070c]">
      {/* code header */}
      <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-white/[0.06] px-2.5 py-2 sm:px-4">
        <div className="flex min-w-0 items-center gap-1.5">
          <span className="grid size-7 place-items-center rounded-lg bg-emerald-500/10 text-emerald-300">
            <Code2 className="size-4" />
          </span>
          <div className="min-w-0">
            <p className="truncate text-[12px] font-semibold text-ink-100">Darli Code</p>
            <p className="truncate font-mono text-[9px] text-ink-400">{projectLabel}</p>
          </div>
        </div>
        <div className="ms-auto flex items-center gap-1.5">
          <ModePicker value="code" align="end" />
          <ModelPicker providerId={providerId} model={model} onChange={(p, m) => set({ providerId: p, model: m })} align="end" width={360} />
          <button onClick={downloadZip} className="hidden rounded-lg p-1.5 text-ink-400 hover:bg-white/5 hover:text-ink-100 sm:grid" title="Download ZIP" aria-label="Download ZIP">
            <Download className="size-4" />
          </button>
        </div>
      </div>

      {/* mobile pane tabs */}
      <div className="flex shrink-0 gap-1 border-b border-white/[0.06] p-1.5 lg:hidden">
        {([
          { id: "files" as const, label: locale === "fa" ? "فایل‌ها" : "Files", icon: FolderTree },
          { id: "editor" as const, label: locale === "fa" ? "ویرایشگر" : "Editor", icon: Code2 },
          { id: "agent" as const, label: locale === "fa" ? "ایجنت" : "Agent", icon: Sparkles },
        ]).map((tab) => (
          <button
            key={tab.id}
            onClick={() => setPane(tab.id)}
            className={cn(
              "flex flex-1 items-center justify-center gap-1.5 rounded-lg py-1.5 text-[11px] transition-colors",
              pane === tab.id ? "bg-white/[0.07] text-ink-100" : "text-ink-400"
            )}
          >
            <tab.icon className="size-3.5" /> {tab.label}
          </button>
        ))}
      </div>

      <div className="flex min-h-0 flex-1">
        {/* file tree */}
        <aside className={cn("min-h-0 w-full shrink-0 flex-col border-e border-white/[0.06] bg-[#090910] lg:flex lg:w-[228px]", pane === "files" ? "flex" : "hidden")}>
          <div className="flex shrink-0 items-center gap-1 border-b border-white/[0.06] px-2 py-2">
            <div className="relative min-w-0 flex-1">
              <Search className="pointer-events-none absolute start-2 top-1/2 size-3 -translate-y-1/2 text-ink-400" />
              <input
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder={locale === "fa" ? "جست‌وجوی فایل…" : "Find file…"}
                className="h-7 w-full rounded-md border border-transparent bg-white/[0.03] ps-7 pe-2 text-[10.5px] text-ink-200 outline-none focus:border-white/10"
              />
            </div>
            <button onClick={newFile} className="grid size-7 place-items-center rounded-md text-ink-400 hover:bg-white/5 hover:text-ink-100" title="New file">
              <FilePlus2 className="size-3.5" />
            </button>
            <button onClick={() => void refresh()} className="grid size-7 place-items-center rounded-md text-ink-400 hover:bg-white/5 hover:text-ink-100" title="Refresh">
              <RefreshCw className={cn("size-3.5", loading && "animate-spin")} />
            </button>
          </div>
          <div className="scroll min-h-0 flex-1 overflow-y-auto p-1.5">
            {filtered.length ? (
              filtered.map((file) => {
                const active = selected === file.path;
                const name = file.path.split("/").pop();
                const dir = file.path.split("/").slice(0, -1).join("/");
                return (
                  <button
                    key={file.path}
                    onClick={() => void openFile(file.path)}
                    className={cn(
                      "group flex w-full items-start gap-2 rounded-md px-2 py-1.5 text-start transition-colors",
                      active ? "bg-emerald-500/10 text-ink-100" : "text-ink-300 hover:bg-white/[0.04]"
                    )}
                  >
                    <FileCode2 className={cn("mt-0.5 size-3.5 shrink-0", active ? "text-emerald-300" : "text-ink-400")} />
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-[11.5px]">{name}</span>
                      {dir && <span className="block truncate font-mono text-[8.5px] text-ink-400/70">{dir}</span>}
                    </span>
                    <span className="mt-0.5 shrink-0 font-mono text-[8px] text-ink-400/60">{formatBytes(file.size)}</span>
                  </button>
                );
              })
            ) : (
              <div className="px-3 py-8 text-center">
                <Files className="mx-auto mb-2 size-5 text-ink-400/60" />
                <p className="text-[11px] text-ink-400">{loading ? t("loading") : locale === "fa" ? "فایلی نیست" : "No files yet"}</p>
                <div className="mt-3 flex flex-col gap-1.5">
                  <button onClick={newFile} className="btn !py-1 !text-[10px]">
                    <FilePlus2 className="size-3" /> {locale === "fa" ? "فایل جدید" : "New file"}
                  </button>
                  <Link href="/build" className="btn !py-1 !text-[10px]">
                    <Sparkles className="size-3" /> {locale === "fa" ? "از یک قالب شروع کن" : "Start from a template"}
                  </Link>
                </div>
              </div>
            )}
          </div>
          <div className="shrink-0 border-t border-white/[0.06] px-2.5 py-2 text-[9px] text-ink-400/70">
            {files.length} files · workspace shared with chat & agent
          </div>
        </aside>

        {/* editor */}
        <section className={cn("min-h-0 min-w-0 flex-1 flex-col bg-[#07070c] lg:flex", pane === "editor" ? "flex" : "hidden")}>
          <div className="flex shrink-0 items-center gap-1.5 border-b border-white/[0.06] px-2.5 py-1.5">
            <button onClick={() => setPane("files")} className="grid size-7 place-items-center rounded-md text-ink-400 hover:bg-white/5 lg:hidden" aria-label="Files">
              <PanelLeft className="size-3.5" />
            </button>
            <div className="flex min-w-0 flex-1 items-center gap-1.5 font-mono text-[10.5px] text-ink-300">
              {selected ? (
                <>
                  <span className="truncate">{selected}</span>
                  {dirty && <span className="size-1.5 shrink-0 rounded-full bg-amber-400" title="Unsaved changes" />}
                  {stale && <span className="shrink-0 rounded bg-amber-400/15 px-1 text-[8px] text-amber-300">changed on disk</span>}
                </>
              ) : (
                <span className="text-ink-400">{locale === "fa" ? "فایلی باز نیست" : "No file open"}</span>
              )}
            </div>
            {stale && (
              <button onClick={() => void reloadSelected()} className="rounded-md bg-amber-400/10 px-1.5 py-1 text-[9px] text-amber-200 hover:bg-amber-400/20">
                {locale === "fa" ? "بازخوانی" : "Reload"}
              </button>
            )}
            <button onClick={() => setShowDiff((v) => !v)} disabled={!selected || isBinary} className={cn("rounded-md px-1.5 py-1 text-[9.5px]", showDiff ? "bg-white/[0.08] text-ink-100" : "text-ink-400 hover:bg-white/5")}>
              Diff
            </button>
            <button onClick={openPreview} disabled={!selected || isBinary} className="hidden rounded-md px-1.5 py-1 text-[9.5px] text-ink-400 hover:bg-white/5 hover:text-ink-100 sm:block" title="Open raw preview">
              <ExternalLink className="size-3" />
            </button>
            <button onClick={downloadFile} disabled={!selected || isBinary} className="hidden rounded-md p-1 text-ink-400 hover:bg-white/5 hover:text-ink-100 sm:grid" title="Download file">
              <Download className="size-3" />
            </button>
            <button onClick={deleteFile} disabled={!selected || dirty} className="rounded-md p-1 text-ink-400 hover:bg-rose-500/10 hover:text-rose-300 disabled:opacity-30" title="Delete file">
              <Trash2 className="size-3" />
            </button>
            <button onClick={() => void saveFile()} disabled={!dirty || saving} className="flex items-center gap-1 rounded-md bg-emerald-500/15 px-2 py-1 text-[9.5px] text-emerald-200 hover:bg-emerald-500/25 disabled:opacity-30">
              {saving ? <Loader2 className="size-3 animate-spin" /> : <Save className="size-3" />} {locale === "fa" ? "ذخیره" : "Save"}
            </button>
          </div>

          <div className="min-h-0 flex-1 overflow-hidden">
            {loadingFile ? (
              <div className="grid h-full place-items-center"><Loader2 className="size-5 animate-spin text-ink-400" /></div>
            ) : !selected ? (
              <div className="grid h-full place-items-center p-6 text-center">
                <div>
                  <Code2 className="mx-auto mb-3 size-7 text-ink-400/50" />
                  <p className="text-[13px] text-ink-300">{locale === "fa" ? "یک فایل انتخاب کنید" : "Open a file to start"}</p>
                  <p className="mt-1 max-w-[40ch] text-[11px] leading-relaxed text-ink-400">
                    {locale === "fa" ? "فایل‌ها بین چت، استودیو، ایجنت و این ویرایشگر مشترک‌اند." : "Files are shared across chat, studio, the agent and this editor."}
                  </p>
                  <Link href="/build" className="btn mt-3 !py-1.5 !text-[11px]">
                    <Sparkles className="size-3" /> {locale === "fa" ? "ساخت از قالب" : "Scaffold a project"}
                  </Link>
                </div>
              </div>
            ) : showDiff ? (
              <DiffView before={savedContent} after={content} />
            ) : isBinary ? (
              <div className="scroll h-full overflow-auto p-4">
                {selected.startsWith("data:image/") || selectedMeta?.kind === "image" || selectedMeta?.kind === "svg" ? (
                  <img
                    src={content.startsWith("data:") ? content : `data:image/svg+xml;charset=utf-8,${encodeURIComponent(content)}`}
                    alt={selected}
                    className="mx-auto max-h-[60vh] rounded-xl border border-white/10"
                  />
                ) : (
                  <p className="text-[12px] text-ink-400">{locale === "fa" ? "پیش‌نمایش این نوع فایل در دسترس نیست." : "Preview is not available for this file type."}</p>
                )}
                <pre className="mt-3 max-h-40 overflow-auto rounded-lg bg-black/40 p-2 font-mono text-[9px] text-ink-400">{content.slice(0, 2000)}</pre>
              </div>
            ) : (
              <div className="flex h-full min-h-0">
                <pre ref={gutterRef} className="hidden w-10 shrink-0 select-none overflow-hidden border-e border-white/[0.04] bg-black/20 py-3 text-end font-mono text-[10px] leading-[1.65] text-ink-400/40 sm:block">
                  {lineNumbers}
                </pre>
                <textarea
                  value={content}
                  onChange={(e) => setContent(e.target.value)}
                  onScroll={(e) => {
                    if (gutterRef.current) gutterRef.current.scrollTop = e.currentTarget.scrollTop;
                  }}
                  spellCheck={false}
                  wrap="off"
                  className="scroll min-h-0 flex-1 resize-none bg-transparent px-3 py-3 font-mono text-[11.5px] leading-[1.65] text-ink-200 outline-none placeholder:text-ink-400"
                  placeholder={locale === "fa" ? "شروع به نوشتن کنید…" : "Start typing…"}
                />
              </div>
            )}
          </div>

          {/* terminal output */}
          <div className="shrink-0 border-t border-white/[0.06] bg-black/30">
            <button onClick={() => setConsoleOpen((v) => !v)} className="flex w-full items-center gap-1.5 px-2.5 py-1 text-[9.5px] text-ink-400 hover:text-ink-200">
              <Terminal className="size-3" /> {locale === "fa" ? "خروجی" : "Output"}
              <span className="ms-auto font-mono text-[8.5px]">{consoleLines.length}</span>
              <ChevronRight className={cn("size-3 transition-transform", consoleOpen && "rotate-90")} />
            </button>
            {consoleOpen && (
              <pre className="scroll max-h-28 overflow-auto border-t border-white/[0.05] px-2.5 py-1.5 font-mono text-[9px] leading-relaxed text-ink-400">
                {consoleLines.join("\n")}
              </pre>
            )}
          </div>
        </section>

        {/* agent */}
        <aside className={cn("min-h-0 w-full shrink-0 flex-col border-s border-white/[0.06] bg-[#090910] lg:flex lg:w-[390px]", pane === "agent" ? "flex" : "hidden")}>
          <div className="flex shrink-0 items-center gap-2 border-b border-white/[0.06] px-3 py-2">
            <span className="grid size-6 place-items-center rounded-md bg-violet-500/15 text-violet-300"><Sparkles className="size-3.5" /></span>
            <div className="min-w-0 flex-1">
              <p className="text-[11.5px] font-medium text-ink-100">{locale === "fa" ? "ایجنت کدنویس" : "Coding agent"}</p>
              <p className="truncate text-[9px] text-ink-400">{locale === "fa" ? "می‌خواند، می‌نویسد، بررسی می‌کند" : "Reads files, writes patches, verifies"}</p>
            </div>
            <button
              onClick={() => {
                stop();
                setAgentMessages([]);
                setPlan([]);
              }}
              className="rounded-md p-1 text-ink-400 hover:bg-white/5 hover:text-ink-100"
              title="Clear conversation"
            >
              <X className="size-3.5" />
            </button>
          </div>

          {plan.length > 0 && (
            <div className="shrink-0 border-b border-white/[0.06] px-3 py-2">
              <p className="mb-1 text-[8.5px] font-medium uppercase tracking-[0.16em] text-ink-400">{locale === "fa" ? "پلن" : "Plan"}</p>
              <div className="space-y-1">
                {plan.slice(0, 6).map((step) => (
                  <p key={step.title} className="flex items-center gap-1.5 text-[10px] text-ink-300">
                    <span className={cn("grid size-3 place-items-center rounded-full border text-[7px]", step.status === "done" ? "border-emerald-400/40 bg-emerald-400/15 text-emerald-300" : step.status === "active" ? "border-violet-400/50 bg-violet-400/15 text-violet-300" : "border-white/15 text-transparent")}>
                      <Check className="size-2" />
                    </span>
                    <span className={cn(step.status === "done" && "text-ink-400 line-through")}>{step.title}</span>
                  </p>
                ))}
              </div>
            </div>
          )}

          <div ref={agentScrollRef} className="scroll min-h-0 flex-1 overflow-y-auto p-3">
            {!agentMessages.length ? (
              <div className="flex h-full flex-col justify-center">
                <div className="mb-3 grid size-9 place-items-center rounded-xl border border-violet-400/20 bg-violet-500/10 text-violet-300">
                  <Sparkles className="size-4" />
                </div>
                <p className="text-[13px] font-medium text-ink-100">{locale === "fa" ? "چه چیزی بسازیم؟" : "What are we building?"}</p>
                <p className="mt-1 text-[11px] leading-relaxed text-ink-400">
                  {locale === "fa"
                    ? "ایجنت فایل‌ها را می‌خواند، پچ می‌نویسد، پلن نگه می‌دارد و خروجی را بررسی می‌کند. تغییرات مستقیم روی فضای کاری اعمال می‌شوند."
                    : "The agent reads files, writes patches, keeps a plan and verifies output. Edits apply directly to the workspace."}
                </p>
                <div className="mt-3 flex flex-col gap-1.5">
                  {SUGGESTIONS.map((suggestion) => (
                    <button key={suggestion} onClick={() => void sendAgent(suggestion)} className="rounded-lg border border-white/[0.07] bg-white/[0.02] px-2.5 py-2 text-start text-[10.5px] text-ink-300 transition-colors hover:border-white/15 hover:text-ink-100">
                      {suggestion}
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              <div className="space-y-4">
                {agentMessages.map((message) => (
                  <div key={message.id} className="space-y-1.5">
                    <p className={cn("text-[9px] font-medium uppercase tracking-[0.14em]", message.role === "user" ? "text-ink-400" : "text-violet-300/80")}>
                      {message.role === "user" ? (locale === "fa" ? "شما" : "You") : "Darli Code"}
                    </p>
                    {message.content && (
                      <div className={cn("whitespace-pre-wrap text-[11.5px] leading-relaxed", message.role === "user" ? "text-ink-200" : "text-ink-300")}>
                        {message.content}
                      </div>
                    )}
                    {message.streaming && !message.content && (
                      <span className="flex items-center gap-1.5 text-[10px] text-ink-400"><Loader2 className="size-3 animate-spin" /> {locale === "fa" ? "در حال کار…" : "Working…"}</span>
                    )}
                    {message.tools?.length ? (
                      <div className="space-y-1">
                        {message.tools.map((tool) => (
                          <details key={tool.call.id} className="rounded-lg border border-white/[0.06] bg-black/20 px-2 py-1">
                            <summary className="flex cursor-pointer items-center gap-1.5 text-[9.5px] text-ink-400">
                              {tool.running ? <Loader2 className="size-2.5 animate-spin text-violet-300" /> : tool.result?.ok ? <Check className="size-2.5 text-emerald-400" /> : <AlertCircle className="size-2.5 text-rose-400" />}
                              <span className="font-mono text-ink-300">{tool.call.name}</span>
                              <span className="truncate text-ink-400/70">{JSON.stringify(tool.call.args).slice(0, 46)}</span>
                            </summary>
                            <pre className="scroll mt-1 max-h-32 overflow-auto whitespace-pre-wrap border-t border-white/[0.05] pt-1 font-mono text-[8.5px] leading-relaxed text-ink-400">
                              {tool.result?.content || "running…"}
                            </pre>
                          </details>
                        ))}
                      </div>
                    ) : null}
                    {message.error && <p className="rounded-md bg-rose-500/10 px-2 py-1 text-[10px] text-rose-300">{message.error}</p>}
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="shrink-0 border-t border-white/[0.06] p-2.5">
            <div className="rounded-xl border border-white/[0.08] bg-white/[0.02]">
              <textarea
                value={agentInput}
                onChange={(e) => setAgentInput(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault();
                    void sendAgent();
                  }
                }}
                rows={2}
                placeholder={locale === "fa" ? "به ایجنت بگویید چه بسازد…" : "Tell the agent what to build…"}
                className="block max-h-32 w-full resize-none bg-transparent px-3 pt-2.5 text-[11.5px] leading-relaxed text-ink-100 outline-none placeholder:text-ink-400"
              />
              <div className="flex items-center justify-between px-2 pb-2">
                <span className="text-[8.5px] text-ink-400/70">{selected ? selected.split("/").pop() : "no file"} · {model}</span>
                {streaming ? (
                  <button onClick={stop} className="grid size-7 place-items-center rounded-lg bg-white/10 text-ink-100" aria-label="Stop"><Square className="size-3 fill-current" /></button>
                ) : (
                  <button
                    onClick={() => void sendAgent()}
                    disabled={!agentInput.trim()}
                    className="grid size-7 place-items-center rounded-lg bg-gradient-to-br from-violet-500 to-indigo-600 text-white disabled:from-white/10 disabled:to-white/10 disabled:text-ink-400"
                    aria-label="Send"
                  >
                    <Send className="size-3.5" />
                  </button>
                )}
              </div>
            </div>
            <p className="mt-1 px-1 text-[8.5px] leading-relaxed text-ink-400/60">
              {locale === "fa" ? "تغییرات مستقیم اعمال می‌شوند · برای ذخیره Cmd/Ctrl+S" : "Edits apply directly · Cmd/Ctrl+S to save"}
            </p>
          </div>
        </aside>
      </div>
    </div>
  );
}

function DiffView({ before, after }: { before: string; after: string }) {
  const lines = useMemo(() => diffLines(before, after), [before, after]);
  const added = lines.filter((l) => l.type === "add").length;
  const removed = lines.filter((l) => l.type === "del").length;
  return (
    <div className="scroll h-full overflow-auto p-3">
      <div className="mb-2 flex items-center gap-2 font-mono text-[9.5px]">
        <span className="text-emerald-300">+{added}</span>
        <span className="text-rose-300">−{removed}</span>
        <span className="text-ink-400">working tree vs saved</span>
      </div>
      <pre className="rounded-lg border border-white/[0.06] bg-black/30 p-2 font-mono text-[10px] leading-[1.7]">
        {lines.map((line, i) => (
          <div key={`${i}-${line.text}`} className={cn(line.type === "add" && "bg-emerald-500/10 text-emerald-200", line.type === "del" && "bg-rose-500/10 text-rose-200", line.type === "context" && "text-ink-400")}>
            <span className="me-2 inline-block w-3 select-none opacity-60">{line.type === "add" ? "+" : line.type === "del" ? "−" : " "}</span>
            {line.text || " "}
          </div>
        ))}
      </pre>
    </div>
  );
}

function diffLines(before: string, after: string) {
  const a = before.split("\n");
  const b = after.split("\n");
  let prefix = 0;
  while (prefix < a.length && prefix < b.length && a[prefix] === b[prefix]) prefix++;
  let suffix = 0;
  while (suffix < a.length - prefix && suffix < b.length - prefix && a[a.length - 1 - suffix] === b[b.length - 1 - suffix]) suffix++;
  const lines: { type: "context" | "add" | "del"; text: string }[] = [];
  for (let i = 0; i < prefix; i++) lines.push({ type: "context", text: a[i] });
  for (let i = prefix; i < a.length - suffix; i++) lines.push({ type: "del", text: a[i] });
  for (let i = prefix; i < b.length - suffix; i++) lines.push({ type: "add", text: b[i] });
  for (let i = a.length - suffix; i < a.length; i++) lines.push({ type: "context", text: a[i] });
  if (lines.length > 400) {
    return [
      ...lines.slice(0, 180),
      { type: "context" as const, text: `… ${lines.length - 240} unchanged lines …` },
      ...lines.slice(-60),
    ];
  }
  return lines;
}
