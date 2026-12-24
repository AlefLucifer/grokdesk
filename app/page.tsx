"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import {
  ArrowRight,
  Clapperboard,
  Download,
  FolderOpen,
  Image as ImageIcon,
  PanelRightOpen,
  Plug,
  Plus,
  Sparkles,
  Wand2,
  Workflow,
  Zap,
} from "lucide-react";
import type { Attachment, ChatMessage, StreamEvent, Usage } from "@/lib/types";
import { useI18n } from "@/lib/i18n";
import { usePrefs, useThreads } from "@/lib/client/store";
import { streamChat } from "@/lib/client/api";
import { useThrottled } from "@/lib/client/hooks";
import { cn, formatClock, uid, downloadBlob } from "@/lib/utils";
import { estimateTokens } from "@/lib/tokens";
import { speak } from "@/lib/client/speech";
import { Composer } from "@/components/composer";
import { MessageView, type DisplayMessage } from "@/components/chat/message";
import { ModelPicker } from "@/components/model-picker";
import { ArtifactPanel } from "@/components/artifact-panel";
import { useToast } from "@/components/toast";
import { Logo } from "@/components/brand";

export default function ChatPage() {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { providerId, model, agentMode, temperature, maxTokens, autoSpeak, customSystem, set } = usePrefs();
  const [panelOpen, setPanelOpen] = useState(false);
  const { threads, activeId, create, addMessage, updateMessage, truncateAfter, update } = useThreads();

  const thread = threads.find((x) => x.id === activeId) ?? null;
  const [input, setInput] = useState("");
  const [attachments, setAttachments] = useState<Attachment[]>([]);
  const [draft, setDraft] = useState<DisplayMessage | null>(null);
  const [streaming, setStreaming] = useState(false);
  const [refreshKey, setRefreshKey] = useState(0);
  const [focusPath, setFocusPath] = useState<string | null>(null);
  const [streamThreadId, setStreamThreadId] = useState<string | null>(null);
  const scrollRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (typeof window === "undefined") return;
    const wide = window.matchMedia("(min-width: 1024px)").matches;
    if (wide && usePrefs.getState().artifactOpen) setPanelOpen(true);
  }, []);
  const abortRef = useRef<AbortController | null>(null);
  const stickRef = useRef(true);
  const draftRef = useRef<DisplayMessage | null>(null);
  const streamThreadRef = useRef<string | null>(null);

  const messages = thread?.messages ?? [];
  const throttledContent = useThrottled(draft?.content ?? "", 45);

  useEffect(() => {
    const el = scrollRef.current;
    if (!el) return;
    const onScroll = () => {
      stickRef.current = el.scrollHeight - el.scrollTop - el.clientHeight < 140;
    };
    el.addEventListener("scroll", onScroll, { passive: true });
    return () => el.removeEventListener("scroll", onScroll);
  }, []);

  useEffect(() => {
    const el = scrollRef.current;
    if (!el || !stickRef.current) return;
    if (!messages.length && !draft) {
      el.scrollTop = 0;
      return;
    }
    el.scrollTop = el.scrollHeight;
  }, [messages.length, throttledContent, draft, draft?.reasoning, draft?.tools?.length, draft?.plan?.length]);

  useEffect(() => {
    if (activeId && streamThreadRef.current && activeId !== streamThreadRef.current) {
      abortRef.current?.abort();
    }
  }, [activeId]);

  useEffect(() => () => abortRef.current?.abort(), []);

  const updateDraft = (patch: Partial<DisplayMessage>) => {
    draftRef.current = { ...(draftRef.current || emptyDraft()), ...patch };
    setDraft(draftRef.current);
  };

  const runTurn = useCallback(
    async (history: ChatMessage[], threadId: string, attachmentsPayload: Attachment[], opts: { agent: boolean; provider: string; model: string }) => {
      setStreaming(true);
      setStreamThreadId(threadId);
      streamThreadRef.current = threadId;
      const controller = new AbortController();
      abortRef.current = controller;
      const base: DisplayMessage = {
        ...emptyDraft(),
        providerId: opts.provider,
        model: opts.model,
        attachments: attachmentsPayload.length ? attachmentsPayload : undefined,
      };
      draftRef.current = base;
      setDraft(base);
      stickRef.current = true;

      const usage: Usage = { promptTokens: 0, completionTokens: 0, totalTokens: 0 };
      let finalError: string | undefined;
      let finish = "stop";
      let steps = 0;
      let files: { path: string; kind: string }[] = [];
      let plan: { title: string; status: string }[] = [];

      try {
        await streamChat(
          {
            providerId: opts.provider,
            model: opts.model,
            agentMode: opts.agent,
            temperature,
            maxTokens,
            system: customSystem || undefined,
            messages: history
              .filter((m) => m.role === "user" || m.role === "assistant")
              .map((m) => ({ role: m.role, content: m.content, attachments: m.attachments })),
          },
          {
            signal: controller.signal,
            onEvent: (event: StreamEvent) => {
              const current = draftRef.current;
              if (!current) return;
              if (event.type === "text") updateDraft({ content: current.content + event.delta });
              else if (event.type === "reasoning") updateDraft({ reasoning: (current.reasoning || "") + event.delta });
              else if (event.type === "tool_start") {
                updateDraft({
                  tools: [...(current.tools || []), { call: event.call, running: true }],
                });
              } else if (event.type === "tool_result") {
                const tools = (current.tools || []).map((tool) =>
                  tool.call.id === event.call.id ? { ...tool, result: event.result, running: false } : tool
                );
                if (!tools.some((x) => x.call.id === event.call.id)) tools.push({ call: event.call, result: event.result, running: false });
                updateDraft({ tools });
              } else if (event.type === "file") {
                files = [...files.filter((f) => f.path !== event.path), { path: event.path, kind: event.kind }];
                updateDraft({ files });
                setFocusPath(event.path);
                setRefreshKey((k) => k + 1);
                if (window.matchMedia("(min-width: 1024px)").matches) {
                  setPanelOpen(true);
                  setPanelOpen(true);
                }
              } else if (event.type === "plan") {
                plan = event.steps;
                updateDraft({ plan });
              } else if (event.type === "usage") {
                usage.promptTokens = event.usage.promptTokens;
                usage.completionTokens = event.usage.completionTokens;
                usage.totalTokens = event.usage.totalTokens;
                usage.savedTokens = event.usage.savedTokens;
                updateDraft({ usage });
              } else if (event.type === "error") {
                finalError = event.message;
                updateDraft({ error: event.message });
              } else if (event.type === "status") {
                if (event.level === "warn") toast(event.message, "info");
              } else if (event.type === "done") {
                finish = event.finish;
                steps = event.steps;
              }
            },
          }
        );
      } catch (err) {
        const message = (err as Error).message || "Stream failed";
        if ((err as Error).name !== "AbortError") {
          finalError = message;
          updateDraft({ error: message });
        }
      } finally {
        const final = draftRef.current;
        const content = final?.content?.trim() || "";
        if (content || final?.tools?.length || finalError) {
          addMessage(threadId, {
            id: uid("m"),
            role: "assistant",
            content,
            reasoning: final?.reasoning,
            toolCalls: final?.tools?.map((x) => x.call),
            toolResults: final?.tools?.map((x) => x.result).filter(Boolean) as ChatMessage["toolResults"],
            plan,
            files: files as ChatMessage["files"],
            usage: usage.totalTokens ? usage : undefined,
            providerId: opts.provider,
            model: opts.model,
            steps: steps || undefined,
            error: finalError,
            createdAt: Date.now(),
          } as ChatMessage);
        }
        setStreaming(false);
        setStreamThreadId(null);
        streamThreadRef.current = null;
        draftRef.current = null;
        setDraft(null);
        setRefreshKey((k) => k + 1);
        if (autoSpeak && content) speak(content, locale);
        void finish;
      }
    },
    [addMessage, autoSpeak, customSystem, locale, maxTokens, set, temperature, toast]
  );

  const send = async (attachmentsPayload: Attachment[]) => {
    const text = input.trim();
    if (!text && !attachmentsPayload.length) return;
    const userMessage: ChatMessage = {
      id: uid("m"),
      role: "user",
      content: text,
      attachments: attachmentsPayload.length ? attachmentsPayload : undefined,
      createdAt: Date.now(),
    };
    let threadId = activeId;
    if (!threadId || !thread) {
      const created = create({ providerId, model, agentMode });
      threadId = created.id;
      addMessage(created.id, userMessage);
      setInput("");
      setAttachments([]);
      void runTurn([userMessage], created.id, attachmentsPayload, { agent: agentMode, provider: providerId, model });
      return;
    }
    addMessage(threadId, userMessage);
    update(threadId, { providerId, model, agentMode });
    setInput("");
    setAttachments([]);
    void runTurn([...messages, userMessage], threadId, attachmentsPayload, { agent: agentMode, provider: providerId, model });
  };

  const stop = () => {
    abortRef.current?.abort();
    toast(t("streamStopped"), "info");
  };

  const regenerate = () => {
    if (!thread || streaming) return;
    const lastUserIndex = [...thread.messages].reverse().findIndex((m) => m.role === "user");
    if (lastUserIndex < 0) return;
    const cut = thread.messages.length - lastUserIndex;
    const history = thread.messages.slice(0, cut);
    if (history.length && history[history.length - 1].role === "assistant") return;
    useThreads.setState((state) => ({
      threads: state.threads.map((th) => (th.id === thread.id ? { ...th, messages: history } : th)),
    }));
    const lastUser = history[history.length - 1];
    void runTurn(history, thread.id, lastUser?.attachments ?? [], {
      agent: thread.agentMode ?? agentMode,
      provider: thread.providerId || providerId,
      model: thread.model || model,
    });
  };

  const editUser = (message: ChatMessage) => {
    if (!thread) return;
    truncateAfter(thread.id, message.id);
    setInput(message.content);
    setTimeout(() => document.querySelector<HTMLTextAreaElement>("textarea")?.focus(), 60);
  };

  const exportThread = () => {
    if (!thread) return;
    const md = thread.messages
      .map((m) => `## ${m.role === "user" ? "You" : "GrokDesk"}\n\n${m.content}${m.files?.length ? `\n\nFiles: ${m.files.map((f) => f.path).join(", ")}` : ""}`)
      .join("\n\n---\n\n");
    downloadBlob(`${thread.title.replace(/[^\w\u0600-\u06FF -]/g, "")}.md`, `# ${thread.title}\n\n${md}`);
  };

  const openFile = (path: string) => {
    setFocusPath(path);
    setPanelOpen(true);
  };

  const showWelcome = !messages.length && !draft;

  return (
    <div className="flex h-full min-h-0">
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="flex shrink-0 items-center gap-2 border-b border-white/[0.06] px-3 py-2 sm:px-4">
          <div className="flex items-center gap-2">
            <ModelPicker providerId={providerId} model={model} onChange={(p, m) => set({ providerId: p, model: m })} />
            {providerId === "demo" && (
              <Link href="/settings" className="hidden items-center gap-1 rounded-full border border-amber-400/25 bg-amber-400/10 px-2 py-1 text-[10px] font-medium text-amber-300 transition-colors hover:bg-amber-400/15 sm:flex">
                <Zap className="size-3" /> {t("demoBadge")} · {t("addKey")}
              </Link>
            )}
            {agentMode && (
              <span className="hidden items-center gap-1 rounded-full border border-violet-400/20 bg-violet-500/10 px-2 py-1 text-[10px] font-medium text-violet-300 md:flex">
                <Sparkles className="size-3" /> {t("agentMode")}
              </span>
            )}
          </div>

          <div className="ms-auto flex items-center gap-0.5">
            <button onClick={exportThread} disabled={!thread?.messages.length} className="hidden rounded-lg p-1.5 text-ink-400 transition-colors hover:bg-white/[0.06] hover:text-ink-100 disabled:opacity-30 sm:grid" title={t("export")} aria-label={t("export")}>
              <Download className="size-4" />
            </button>
            <button
              onClick={() => {
                const next = !panelOpen;
                setPanelOpen(next);
                if (window.matchMedia("(min-width: 1024px)").matches) set({ artifactOpen: next });
              }}
              className={cn(
                "flex items-center gap-1.5 rounded-lg px-2 py-1.5 text-[11px] transition-colors",
                panelOpen ? "bg-white/[0.07] text-ink-100" : "text-ink-400 hover:bg-white/[0.06] hover:text-ink-100"
              )}
              title={t("workspace")}
            >
              <PanelRightOpen className="size-4" />
              <span className="hidden sm:inline">{t("workspace")}</span>
            </button>
            <button onClick={() => { setInput(""); setAttachments([]); useThreads.getState().setActive(null); }} className="grid size-8 place-items-center rounded-lg text-ink-400 transition-colors hover:bg-white/[0.06] hover:text-ink-100" title={t("newChat")} aria-label={t("newChat")}>
              <Plus className="size-4" />
            </button>
          </div>
        </header>

        <div ref={scrollRef} className="scroll min-h-0 flex-1 overflow-y-auto overscroll-contain">
          <div className="mx-auto w-full max-w-[850px] px-4 pb-6 pt-5 sm:px-6">
            {showWelcome ? (
              <Welcome onPick={setInput} />
            ) : (
              <div className="flex flex-col gap-6">
                {messages.map((message, i) => (
                  <MessageView
                    key={message.id}
                    message={message}
                    isLast={i === messages.length - 1}
                    onRegenerate={regenerate}
                    onEdit={message.role === "user" ? () => editUser(message) : undefined}
                    onOpenFile={openFile}
                  />
                ))}
                {draft && (
                  <MessageView
                    message={{
                      ...draft,
                      content: throttledContent,
                      streaming: true,
                    }}
                    isLast
                    onOpenFile={openFile}
                  />
                )}
                {streaming && !draft && <TypingPlaceholder />}
              </div>
            )}
          </div>
        </div>

        <div className={cn("relative shrink-0", streaming && "before:absolute before:-top-10 before:inset-x-0 before:h-10 before:bg-gradient-to-t before:from-[#07070c] before:to-transparent")}>
          <Composer
            value={input}
            onChange={setInput}
            onSend={send}
            onStop={stop}
            streaming={streaming}
            autoFocus
            draftAttachments={attachments}
            onAttachmentsChange={setAttachments}
          />
        </div>
      </div>

      <ArtifactPanel
        open={panelOpen}
        onClose={() => {
          setPanelOpen(false);
          set({ artifactOpen: false });
        }}
        focusPath={focusPath}
        refreshKey={refreshKey}
      />
    </div>
  );
}

function emptyDraft(): DisplayMessage {
  return {
    id: "draft",
    role: "assistant",
    content: "",
    createdAt: Date.now(),
    tools: [],
    files: [],
  };
}

function TypingPlaceholder() {
  return (
    <div className="flex items-center gap-3">
      <div className="size-7 rounded-lg bg-white/5" />
      <div className="h-3 w-40 shimmer rounded-full bg-white/5" />
    </div>
  );
}

function Welcome({ onPick }: { onPick: (text: string) => void }) {
  const { t, locale } = useI18n();
  const ideas = [
    { icon: Wand2, key: "idea1" as const, tint: "from-violet-500/20 to-fuchsia-500/5", iconColor: "text-violet-300" },
    { icon: Clapperboard, key: "idea2" as const, tint: "from-cyan-500/20 to-blue-500/5", iconColor: "text-cyan-300" },
    { icon: ImageIcon, key: "idea3" as const, tint: "from-rose-500/20 to-orange-500/5", iconColor: "text-rose-300" },
    { icon: Workflow, key: "idea4" as const, tint: "from-emerald-500/20 to-teal-500/5", iconColor: "text-emerald-300" },
  ];
  const caps = [
    { icon: Sparkles, label: locale === "fa" ? "ایجنت با ابزار" : "Agent + tools" },
    { icon: Clapperboard, label: locale === "fa" ? "استودیو رسانه" : "Media studio" },
    { icon: Plug, label: locale === "fa" ? "۹ کانکتور واقعی" : "9 real connectors" },
    { icon: FolderOpen, label: locale === "fa" ? "فضای کاری فایل" : "File workspace" },
  ];

  return (
    <div className="flex min-h-[calc(100dvh-260px)] flex-col items-center justify-center py-10 text-center">
      <div className="mb-6 hidden sm:block">
        <Logo mark />
      </div>
      <span className="mb-5 inline-flex items-center gap-1.5 rounded-full border border-white/10 bg-white/[0.03] px-3 py-1 text-[10.5px] text-ink-300">
        <span className="size-1.5 rounded-full bg-emerald-400" />
        {t("tagline")} · GrokDesk 1.0
      </span>
      <h1 className="max-w-[16ch] text-[clamp(28px,5vw,44px)] font-semibold leading-[1.12] tracking-[-0.03em] text-ink-100">
        {locale === "fa" ? (
          <>
            امروز چه چیزی <span className="gradient-text">بسازیم</span>؟
          </>
        ) : (
          <>
            What should we <span className="gradient-text">build</span> today?
          </>
        )}
      </h1>
      <p className="mt-3 max-w-[52ch] text-[13.5px] leading-relaxed text-ink-400">{t("welcomeSub")}</p>

      <div className="mt-7 grid w-full max-w-[680px] grid-cols-1 gap-2.5 sm:grid-cols-2">
        {ideas.map((idea) => {
          const Icon = idea.icon;
          return (
            <button
              key={idea.key}
              onClick={() => onPick(t(idea.key))}
              className="group relative flex items-start gap-3 overflow-hidden rounded-xl border border-white/[0.07] bg-white/[0.02] p-3.5 text-start transition-all hover:-translate-y-0.5 hover:border-white/[0.14] hover:bg-white/[0.04]"
            >
              <div className={cn("grid size-8 shrink-0 place-items-center rounded-lg bg-gradient-to-br ring-1 ring-white/10", idea.tint)}>
                <Icon className={cn("size-4", idea.iconColor)} />
              </div>
              <span className="flex-1 text-[12.5px] leading-relaxed text-ink-200">{t(idea.key)}</span>
              <ArrowRight className="mt-1 size-3.5 shrink-0 text-ink-400/40 transition-transform group-hover:translate-x-0.5 group-hover:text-ink-300 rtl:rotate-180 rtl:group-hover:-translate-x-0.5" />
            </button>
          );
        })}
      </div>

      <div className="mt-6 hidden flex-wrap items-center justify-center gap-2 sm:flex">
        {caps.map((c) => (
          <span key={c.label} className="chip !py-1">
            <c.icon className="size-3 text-violet-300/80" />
            {c.label}
          </span>
        ))}
      </div>

      <div className="mt-7 flex items-center gap-2 text-[10.5px] text-ink-400/70">
        <span className="size-1 rounded-full bg-emerald-400" />
        {locale === "fa" ? "حالت دمو فعال است — برای مدل‌های واقعی کلید اضافه کنید" : "Demo engine active — add a provider key for real models"}
        <Link href="/settings" className="text-violet-300 hover:underline">
          {t("settings")}
        </Link>
      </div>
    </div>
  );
}
