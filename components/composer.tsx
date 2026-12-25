"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { ArrowUp, AudioLines, Mic, MicOff, Paperclip, Square, X, FileText } from "lucide-react";
import type { Attachment } from "@/lib/types";
import { useI18n } from "@/lib/i18n";
import { usePrefs } from "@/lib/client/store";
import { cn, formatBytes, IMAGE_EXT, TEXT_EXT, extOf, uid } from "@/lib/utils";
import { estimateTokens } from "@/lib/tokens";
import { ModelPicker } from "./model-picker";
import { ModePicker } from "./mode-picker";
import type { Mode } from "@/lib/types";
import { useToast } from "./toast";
import { stopSpeaking } from "@/lib/client/speech";

const MAX_TEXT = 180_000;
const MAX_IMAGE = 5_500_000;
const MAX_FILES = 6;

export function Composer({
  value,
  onChange,
  onSend,
  onStop,
  streaming,
  autoFocus,
  draftAttachments,
  onAttachmentsChange,
  onVoiceSend,
}: {
  value: string;
  onChange: (v: string) => void;
  onSend: (attachments: Attachment[]) => void;
  onStop: () => void;
  streaming?: boolean;
  autoFocus?: boolean;
  draftAttachments: Attachment[];
  onAttachmentsChange: (a: Attachment[]) => void;
  /** Send a final speech transcript directly (hands-free voice conversation). */
  onVoiceSend?: (text: string) => void;
}) {
  const { t, locale } = useI18n();
  const { providerId, model, agentMode, mode: storedMode, set } = usePrefs();
  const mode: Mode = storedMode ?? (agentMode ? "agent" : "chat");
  const toast = useToast();
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const fileRef = useRef<HTMLInputElement>(null);
  const recognition = useRef<{ stop: () => void; start: () => void } | null>(null);
  const [listening, setListening] = useState(false);
  const [voiceChat, setVoiceChat] = useState(false);
  const [dragging, setDragging] = useState(false);
  const attachments = draftAttachments;
  const voiceRef = useRef(false);
  const streamingRef = useRef(Boolean(streaming));
  const sendRef = useRef(onVoiceSend);
  const autoSpeakBefore = useRef<boolean | null>(null);
  streamingRef.current = Boolean(streaming);
  sendRef.current = onVoiceSend;

  useEffect(() => {
    const el = textareaRef.current;
    if (!el) return;
    el.style.height = "auto";
    el.style.height = `${Math.min(220, el.scrollHeight)}px`;
  }, [value]);

  useEffect(() => {
    if (autoFocus) setTimeout(() => textareaRef.current?.focus(), 150);
  }, [autoFocus]);

  const addFiles = useCallback(
    async (files: FileList | File[]) => {
      const list = Array.from(files);
      const next: Attachment[] = [];
      for (const file of list) {
        if (attachments.length + next.length >= MAX_FILES) {
          toast(`Up to ${MAX_FILES} attachments per message`, "error");
          break;
        }
        const ext = extOf(file.name);
        const isImage = file.type.startsWith("image/") && IMAGE_EXT.includes(ext);
        const isText = file.type.startsWith("text/") || TEXT_EXT.includes(ext) || ["application/json", "application/xml"].includes(file.type);
        if (isImage) {
          if (file.size > MAX_IMAGE) {
            toast(`${file.name} is larger than 5.5MB`, "error");
            continue;
          }
          const dataUrl = await readAsDataUrl(file);
          next.push({ id: uid("att"), name: file.name, mime: file.type || "image/png", size: file.size, dataUrl });
        } else if (isText) {
          if (file.size > MAX_TEXT) {
            toast(`${file.name} is too large to inline (max 180KB)`, "error");
            continue;
          }
          const text = await file.text();
          next.push({ id: uid("att"), name: file.name, mime: file.type || "text/plain", size: file.size, text });
        } else {
          toast(`${file.name}: binary files can't be sent to the model. Use the Workspace to store them.`, "error");
        }
      }
      if (next.length) onAttachmentsChange([...attachments, ...next]);
    },
    [attachments, onAttachmentsChange, toast]
  );

  const send = () => {
    if (streaming) return;
    if (!value.trim() && !attachments.length) return;
    onSend(attachments);
  };

  const startRecognition = useCallback((handsFree: boolean) => {
    const w = window as unknown as { SpeechRecognition?: new () => SpeechRecognitionLike; webkitSpeechRecognition?: new () => SpeechRecognitionLike };
    const SR = w.SpeechRecognition || w.webkitSpeechRecognition;
    if (!SR) {
      toast(locale === "fa" ? "مرورگر شما ورودی صوتی را پشتیبانی نمی‌کند" : "Voice input isn't supported in this browser", "error");
      setVoiceChat(false);
      voiceRef.current = false;
      if (autoSpeakBefore.current !== null) {
        set({ autoSpeak: autoSpeakBefore.current });
        autoSpeakBefore.current = null;
      }
      return;
    }
    recognition.current?.stop();
    const rec = new SR();
    rec.lang = locale === "fa" ? "fa-IR" : "en-US";
    rec.continuous = handsFree;
    rec.interimResults = false;
    rec.onresult = (event: SpeechResultEventLike) => {
      let final = "";
      for (let i = event.resultIndex; i < event.results.length; i++) {
        if (event.results[i].isFinal) final += event.results[i][0].transcript;
      }
      const text = final.trim();
      if (!text) return;
      if (handsFree && sendRef.current && !streamingRef.current) {
        // Stop capturing before the reply is spoken, otherwise the microphone
        // hears the TTS output and sends it back to the model.
        rec.stop();
        setListening(false);
        onChange("");
        sendRef.current(text);
      } else if (!handsFree) {
        onChange(`${value}${value ? " " : ""}${text}`);
      }
    };
    rec.onend = () => {
      setListening(false);
      // Continuous Chrome sessions still end on silence. The effect below
      // restarts them after the model reply (and after TTS finishes).
    };
    rec.onerror = (event: unknown) => {
      setListening(false);
      const code = (event as { error?: string })?.error;
      if (code === "not-allowed" || code === "service-not-allowed") {
        setVoiceChat(false);
        voiceRef.current = false;
        if (autoSpeakBefore.current !== null) {
          set({ autoSpeak: autoSpeakBefore.current });
          autoSpeakBefore.current = null;
        }
        toast(locale === "fa" ? "دسترسی میکروفون داده نشد" : "Microphone permission was denied", "error");
      } else if (code !== "aborted" && code !== "no-speech") {
        toast(locale === "fa" ? "خطا در تشخیص گفتار" : "Speech recognition failed", "error");
      }
    };
    try {
      rec.start();
      recognition.current = rec as unknown as { stop: () => void; start: () => void };
      setListening(true);
    } catch {
      setListening(false);
    }
  }, [locale, onChange, toast, value]);

  const toggleMic = () => {
    if (voiceChat) {
      setVoiceChat(false);
      voiceRef.current = false;
      recognition.current?.stop();
      setListening(false);
      return;
    }
    if (listening) {
      recognition.current?.stop();
      setListening(false);
      return;
    }
    startRecognition(false);
  };

  const toggleVoiceChat = () => {
    if (voiceChat) {
      setVoiceChat(false);
      voiceRef.current = false;
      recognition.current?.stop();
      setListening(false);
      stopSpeaking();
      if (autoSpeakBefore.current !== null) {
        set({ autoSpeak: autoSpeakBefore.current });
        autoSpeakBefore.current = null;
      }
      return;
    }
    if (!onVoiceSend) {
      toast(locale === "fa" ? "گفت‌وگوی صوتی در این صفحه فعال نیست" : "Voice conversation isn't available on this page", "error");
      return;
    }
    stopSpeaking();
    setVoiceChat(true);
    voiceRef.current = true;
    autoSpeakBefore.current = usePrefs.getState().autoSpeak;
    set({ autoSpeak: true });
    onChange("");
    startRecognition(true);
  };

  useEffect(() => {
    if (!voiceChat || streaming || listening) return;
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout>;
    const attempt = () => {
      if (cancelled) return;
      // Never open the mic while the assistant is still speaking.
      if (typeof window !== "undefined" && window.speechSynthesis?.speaking) {
        timer = setTimeout(attempt, 450);
        return;
      }
      startRecognition(true);
    };
    timer = setTimeout(attempt, 650);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [voiceChat, streaming, listening, startRecognition]);

  useEffect(() => {
    if (!voiceChat) return;
    const stop = () => {
      recognition.current?.stop();
      stopSpeaking();
    };
    window.addEventListener("beforeunload", stop);
    return () => window.removeEventListener("beforeunload", stop);
  }, [voiceChat]);

  useEffect(() => {
    return () => {
      recognition.current?.stop();
      if (autoSpeakBefore.current !== null) {
        set({ autoSpeak: autoSpeakBefore.current });
        autoSpeakBefore.current = null;
      }
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const chars = value.length + attachments.reduce((n, a) => n + (a.text?.length || 0), 0);
  const tokens = estimateTokens(value) + attachments.reduce((n, a) => n + (a.text ? estimateTokens(a.text) : 350), 0);
  const showTokens = chars > 0;

  return (
    <div
      className={cn(
        "relative mx-auto w-full max-w-[820px] px-3 pb-3 sm:px-5",
        dragging && "drag-over rounded-2xl"
      )}
      onDragOver={(e) => {
        e.preventDefault();
        setDragging(true);
      }}
      onDragLeave={() => setDragging(false)}
      onDrop={(e) => {
        e.preventDefault();
        setDragging(false);
        if (e.dataTransfer.files?.length) void addFiles(e.dataTransfer.files);
      }}
    >
      <div
        className={cn(
          "relative rounded-2xl border border-white/[0.09] bg-[#0d0d14]/92 shadow-[0_-8px_50px_-20px_rgba(0,0,0,.7)] backdrop-blur-xl transition-all focus-within:border-violet-400/35 focus-within:shadow-[0_0_0_4px_rgba(139,92,246,.07),0_20px_60px_-20px_rgba(0,0,0,.9)]",
          listening && "border-rose-400/40"
        )}
      >
        {!!attachments.length && (
          <div className="flex flex-wrap gap-1.5 border-b border-white/[0.06] px-3 py-2">
            {attachments.map((a) => (
              <span key={a.id} className="group flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/[0.04] py-1 pe-1 ps-1.5 text-[11px] text-ink-200">
                {a.dataUrl ? (
                  <img src={a.dataUrl} alt="" className="size-6 rounded object-cover" />
                ) : (
                  <FileText className="size-3.5 text-ink-400" />
                )}
                <span className="max-w-[140px] truncate">{a.name}</span>
                <span className="text-[9px] text-ink-400">{formatBytes(a.size)}</span>
                <button
                  onClick={() => onAttachmentsChange(attachments.filter((x) => x.id !== a.id))}
                  className="grid size-4 place-items-center rounded text-ink-400 hover:bg-white/10 hover:text-rose-300"
                  aria-label="Remove"
                >
                  <X className="size-3" />
                </button>
              </span>
            ))}
          </div>
        )}

        {voiceChat && (
          <div className="flex items-center gap-2 border-b border-emerald-400/15 bg-emerald-500/[0.06] px-3 py-1.5 text-[10.5px] text-emerald-200/90">
            <span className={cn("size-1.5 rounded-full bg-emerald-400", listening ? "animate-pulse" : "opacity-40")} />
            {locale === "fa"
              ? listening ? "گوش می‌دهم — صحبت کنید" : streaming ? "مدل در حال پاسخ است…" : "آمادهٔ گفت‌وگو…"
              : listening ? "Listening — speak naturally" : streaming ? "Model is replying…" : "Ready to talk…"}
          </div>
        )}
        <textarea
          ref={textareaRef}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) {
              e.preventDefault();
              send();
            }
          }}
          onPaste={(e) => {
            const files = e.clipboardData?.files;
            if (files?.length) {
              e.preventDefault();
              void addFiles(files);
            }
          }}
          rows={1}
          placeholder={
            mode === "agent"
              ? t("placeholderAgent")
              : mode === "chat"
                ? t("placeholder")
                : mode === "think"
                  ? locale === "fa" ? "یک مسئلهٔ سخت را مطرح کنید — گزینه‌ها و ریسک‌ها را می‌سنجم…" : "Pose a hard problem — I'll weigh options and risks…"
                  : mode === "deep"
                    ? locale === "fa" ? "چه چیزی را عمیق پژوهش کنم؟ چند منبع را می‌خوانم و مستند می‌نویسم…" : "What should I research deeply? I'll read multiple sources and cite them…"
                    : mode === "google"
                      ? locale === "fa" ? "جست‌وجوی گوگل برای چه چیزی؟" : "What should I find on Google?"
                      : mode === "code"
                        ? locale === "fa" ? "چه چیزی بسازم یا درست کنم؟" : "What should I build or fix?"
                        : locale === "fa" ? "از وب زنده چه می‌خواهید بدانید؟" : "What do you need from the live web?"
          }
          className="block max-h-[220px] w-full resize-none bg-transparent px-4 pb-1 pt-3.5 text-[14px] leading-relaxed text-ink-100 outline-none placeholder:text-ink-400/80"
        />

        <div className="flex items-center gap-1 px-2 pb-2 pt-1">
          <input
            ref={fileRef}
            type="file"
            multiple
            hidden
            onChange={(e) => {
              if (e.target.files) void addFiles(e.target.files);
              e.target.value = "";
            }}
          />
          <button
            onClick={() => fileRef.current?.click()}
            className="grid size-8 place-items-center rounded-lg text-ink-400 transition-colors hover:bg-white/[0.06] hover:text-ink-100"
            title={t("attach")}
            aria-label={t("attach")}
          >
            <Paperclip className="size-4" />
          </button>

          <ModePicker />

          <ModelPicker
            providerId={providerId}
            model={model}
            onChange={(provider, m) => set({ providerId: provider, model: m })}
            kinds={["chat", "image"]}
          />

          <div className="ms-auto flex items-center gap-1">
            {showTokens && (
              <span className={cn("hidden px-1.5 text-[10px] tabular-nums sm:block", tokens > 32000 ? "text-amber-400" : "text-ink-400/70")}>
                ~{tokens.toLocaleString()} tok
              </span>
            )}
            <button
              onClick={toggleMic}
              className={cn(
                "grid size-8 place-items-center rounded-lg transition-colors",
                listening && !voiceChat ? "bg-rose-500/20 text-rose-300" : "text-ink-400 hover:bg-white/[0.06] hover:text-ink-100"
              )}
              title={t("voice")}
              aria-label={t("voice")}
            >
              {listening && !voiceChat ? <MicOff className="size-4" /> : <Mic className="size-4" />}
            </button>
            <button
              onClick={toggleVoiceChat}
              className={cn(
                "grid size-8 place-items-center rounded-lg transition-colors",
                voiceChat ? "bg-emerald-500/20 text-emerald-300" : "text-ink-400 hover:bg-white/[0.06] hover:text-ink-100"
              )}
              title={locale === "fa" ? "گفت‌وگوی صوتی" : "Voice conversation"}
              aria-label={locale === "fa" ? "گفت‌وگوی صوتی" : "Voice conversation"}
            >
              <AudioLines className={cn("size-4", voiceChat && listening && "animate-pulse")} />
            </button>
            {streaming ? (
              <button
                onClick={onStop}
                className="grid size-9 place-items-center rounded-xl border border-white/15 bg-white/[0.08] text-ink-100 transition-colors hover:bg-white/[0.14]"
                aria-label={t("stop")}
                title={t("stop")}
              >
                <Square className="size-3.5 fill-current" />
              </button>
            ) : (
              <button
                onClick={send}
                disabled={!value.trim() && !attachments.length}
                className="grid size-9 place-items-center rounded-xl bg-gradient-to-br from-violet-500 to-indigo-600 text-white shadow-[0_6px_20px_-6px_rgba(139,92,246,.9)] transition-all hover:from-violet-400 hover:to-indigo-500 disabled:from-white/10 disabled:to-white/10 disabled:text-ink-400 disabled:shadow-none"
                aria-label={t("send")}
                title={t("send")}
              >
                <ArrowUp className="size-4" />
              </button>
            )}
          </div>
        </div>
      </div>
      <div className="mt-1.5 hidden items-center justify-between px-1 text-[10px] text-ink-400/60 sm:flex">
        <span>{t("sendHint")}</span>
        <span className="flex items-center gap-2">
          <span>{providerId === "demo" ? t("demoHint") : "Streaming · tools · failover"}</span>
        </span>
      </div>
    </div>
  );
}

interface SpeechRecognitionLike {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  onresult: (event: SpeechResultEventLike) => void;
  onend: () => void;
  onerror: (event?: { error?: string }) => void;
  start: () => void;
  stop: () => void;
}

interface SpeechResultEventLike {
  resultIndex: number;
  results: { length: number; isFinal: boolean; [index: number]: { transcript: string } }[];
}

function readAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(reader.error);
    reader.readAsDataURL(file);
  });
}
