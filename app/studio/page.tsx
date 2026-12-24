"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import Link from "next/link";
import {
  AlertTriangle,
  Clapperboard,
  Cpu,
  Download,
  ExternalLink,
  Image as ImageIcon,
  Loader2,
  Play,
  Save,
  Sparkles,
  Square,
  Wand2,
  Film,
  Code2,
} from "lucide-react";
import { useI18n } from "@/lib/i18n";
import { usePrefs } from "@/lib/client/store";
import { api } from "@/lib/client/api";
import { useResource } from "@/lib/client/hooks";
import type { ProviderInfo } from "@/lib/types";
import { useToast } from "@/components/toast";
import { PageHeader, PageShell } from "@/components/page-header";
import { ModelPicker } from "@/components/model-picker";
import { CodeBlock } from "@/components/markdown";
import { cn, downloadBlob } from "@/lib/utils";

export default function StudioPage() {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { providerId, model, set } = usePrefs();
  const [tab, setTab] = useState<"image" | "video">("image");
  const [prompt, setPrompt] = useState("");
  const [aspect, setAspect] = useState<"square" | "landscape" | "portrait">("square");
  const [code, setCode] = useState("");
  const [appliedCode, setAppliedCode] = useState("");
  const [engine, setEngine] = useState("");
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [showCode, setShowCode] = useState(false);
  const [source, setSource] = useState<"model" | "code">("model");
  const [mediaProviderId, setMediaProviderId] = useState("");
  const [mediaModel, setMediaModel] = useState("");
  const [mediaUrl, setMediaUrl] = useState("");
  const [native, setNative] = useState(false);
  const [recording, setRecording] = useState(false);
  const [elapsed, setElapsed] = useState(0);
  const iframeRef = useRef<HTMLIFrameElement>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const timerRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const autoStopRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const { data: providerData, refresh: refreshProviders } = useResource<{ providers: ProviderInfo[] }>("/api/providers");
  const mediaModels = useMemo(
    () =>
      (providerData?.providers ?? [])
        .filter((p) => p.id !== "demo" && p.hasKey && p.enabled)
        .flatMap((p) => p.models.filter((m) => (m.kind ?? "chat") === tab).map((m) => ({ provider: p, model: m }))),
    [providerData, tab]
  );
  const nativeVideoUrl = tab === "video" && native && mediaUrl ? mediaUrl : "";
  const nativeImageUrl = tab === "image" && native && mediaUrl ? mediaUrl : "";

  const imageSrc = useMemo(() => {
    if (nativeImageUrl) return nativeImageUrl;
    if (!appliedCode) return "";
    if (appliedCode.startsWith("data:image/")) return appliedCode;
    if (/^https?:\/\//.test(appliedCode)) return appliedCode;
    if (appliedCode.trim().startsWith("<svg")) return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(appliedCode)}`;
    return "";
  }, [appliedCode, nativeImageUrl]);

  useEffect(() => {
    return () => {
      if (timerRef.current) clearInterval(timerRef.current);
      if (autoStopRef.current) clearTimeout(autoStopRef.current);
      if (recorderRef.current?.state === "recording") recorderRef.current.stop();
    };
  }, []);

  const generate = async () => {
    if (!prompt.trim() || busy) return;
    setBusy(true);
    setNote("");
    try {
      const data = await api<{
        code: string;
        url?: string;
        engine: string;
        note?: string;
        native?: boolean;
        mediaKind?: string;
      }>("/api/studio", {
        method: "POST",
        body: JSON.stringify({
          kind: tab,
          prompt,
          providerId,
          model,
          aspect,
          engine: source,
          mediaProviderId: mediaProviderId || undefined,
          mediaModel: mediaModel || undefined,
        }),
      });
      setCode(data.code || "");
      setAppliedCode(data.code || "");
      setMediaUrl(data.url || (data.code.startsWith("data:image/") || data.code.startsWith("data:video/") ? data.code : "") || "");
      setNative(Boolean(data.native));
      setEngine(data.engine);
      setNote(data.note || "");
      void refreshProviders();
      toast(locale === "fa" ? "ساخته شد" : "Generated", "success");
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setBusy(false);
    }
  };

  const saveToWorkspace = async () => {
    if (!appliedCode && !mediaUrl) return;
    const slug = prompt.trim().slice(0, 32).replace(/[^a-zA-Z0-9\u0600-\u06FF]+/g, "-").replace(/^-|-$/g, "") || tab;
    const stamp = Date.now().toString(36);
    try {
      if (nativeVideoUrl || (native && mediaUrl && !appliedCode)) {
        const path = `studio/${slug}-${stamp}.md`;
        const manifest = `# ${prompt.slice(0, 120)}\n\n- Kind: ${tab}\n- Engine: ${engine}\n- Native: yes\n- Provider URL: ${mediaUrl}\n- Created: ${new Date().toISOString()}\n\n> This is a hosted media link. Download the file from the preview to keep a permanent copy.\n`;
        await api("/api/workspace", { method: "POST", body: JSON.stringify({ path, content: manifest, kind: "text" }) });
        toast(`${t("saved")} · ${path}`, "success");
        return;
      }
      const ext = tab === "image" ? (appliedCode.startsWith("data:image/") ? "png" : "svg") : native ? "mp4" : "html";
      const path = `studio/${slug}-${stamp}.${ext}`;
      await api("/api/workspace", {
        method: "POST",
        body: JSON.stringify({ path, content: appliedCode, kind: tab === "image" ? (ext === "png" ? "image" : "svg") : "html" }),
      });
      toast(`${t("saved")} · ${path}`, "success");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const exportPng = async () => {
    if (!imageSrc) return;
    try {
      const img = new Image();
      img.crossOrigin = "anonymous";
      await new Promise<void>((resolve, reject) => {
        img.onload = () => resolve();
        img.onerror = () => reject(new Error("Could not render SVG"));
        img.src = imageSrc;
      });
      const canvas = document.createElement("canvas");
      canvas.width = 1600;
      canvas.height = aspect === "landscape" ? 900 : aspect === "portrait" ? 2400 : 1600;
      const ctx = canvas.getContext("2d")!;
      ctx.fillStyle = "#07070c";
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
      canvas.toBlob((blob) => {
        if (!blob) return toast("PNG export failed", "error");
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `darli-${Date.now()}.png`;
        a.click();
        setTimeout(() => URL.revokeObjectURL(url), 1500);
      }, "image/png");
    } catch (err) {
      toast((err as Error).message, "error");
    }
  };

  const startRecording = async () => {
    const doc = iframeRef.current?.contentDocument;
    const canvas = doc?.querySelector("canvas");
    if (!canvas) {
      toast(locale === "fa" ? "کانواسی برای ضبط پیدا نشد" : "No canvas found in the scene", "error");
      return;
    }
    if (typeof MediaRecorder === "undefined") {
      toast("MediaRecorder is not supported in this browser", "error");
      return;
    }
    const stream = canvas.captureStream(30);
    const mime = ["video/webm;codecs=vp9", "video/webm;codecs=vp8", "video/webm"].find((type) => MediaRecorder.isTypeSupported(type)) || "";
    const recorder = new MediaRecorder(stream, mime ? { mimeType: mime, videoBitsPerSecond: 6_000_000 } : undefined);
    chunksRef.current = [];
    recorder.ondataavailable = (event) => {
      if (event.data.size) chunksRef.current.push(event.data);
    };
    recorder.onstop = () => {
      const blob = new Blob(chunksRef.current, { type: "video/webm" });
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = `darli-${Date.now()}.webm`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 2000);
      setRecording(false);
      toast(locale === "fa" ? "ویدیو ذخیره شد" : "Video exported", "success");
    };
    recorder.start(250);
    recorderRef.current = recorder;
    setRecording(true);
    setElapsed(0);
    const started = Date.now();
    timerRef.current = setInterval(() => setElapsed(Math.floor((Date.now() - started) / 1000)), 500);
    autoStopRef.current = setTimeout(() => stopRecording(), 18_000);
  };

  const stopRecording = () => {
    if (timerRef.current) clearInterval(timerRef.current);
    if (autoStopRef.current) clearTimeout(autoStopRef.current);
    if (recorderRef.current?.state === "recording") recorderRef.current.stop();
    setRecording(false);
  };

  const downloadCode = () => {
    if (nativeVideoUrl || (native && mediaUrl && !appliedCode)) {
      window.open(mediaUrl, "_blank", "noopener,noreferrer");
      return;
    }
    if (!appliedCode) return;
    downloadBlob(`darli-${Date.now()}.${tab === "image" ? (appliedCode.startsWith("data:image/") ? "png" : "svg") : "html"}`, appliedCode, "text/plain");
  };

  return (
    <PageShell wide>
      <PageHeader
        icon={<Clapperboard className="size-4" />}
        title={t("studioTitle")}
        subtitle={t("studioSub")}
        actions={
          source === "code" ? (
            <div className="flex items-center gap-2">
              <ModelPicker providerId={providerId} model={model} onChange={(p, m) => set({ providerId: p, model: m })} align="end" />
            </div>
          ) : undefined
        }
      />

      <div className="mb-4 flex w-fit rounded-xl border border-white/[0.08] bg-white/[0.02] p-1">
        <button
          onClick={() => {
            setTab("image");
            setCode("");
            setAppliedCode("");
            setEngine("");
            setMediaUrl("");
            setNative(false);
            setNote("");
            setMediaModel("");
            setMediaProviderId("");
          }}
          className={cn("flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-[12px] transition-colors", tab === "image" ? "bg-white/[0.08] text-ink-100" : "text-ink-400 hover:text-ink-200")}
        >
          <ImageIcon className="size-3.5" /> {t("imageTab")}
        </button>
        <button
          onClick={() => {
            setTab("video");
            setCode("");
            setAppliedCode("");
            setEngine("");
            setMediaUrl("");
            setNative(false);
            setNote("");
            setMediaModel("");
            setMediaProviderId("");
          }}
          className={cn("flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-[12px] transition-colors", tab === "video" ? "bg-white/[0.08] text-ink-100" : "text-ink-400 hover:text-ink-200")}
        >
          <Film className="size-3.5" /> {t("videoTab")}
        </button>
      </div>

      <div className="grid gap-4 lg:h-[calc(100dvh-250px)] lg:min-h-[560px] lg:grid-cols-[360px_minmax(0,1fr)]">
        <div className="panel flex flex-col gap-3 rounded-2xl p-4 lg:h-full">
          <div>
            <label className="mb-1.5 block text-[10.5px] font-medium uppercase tracking-[0.12em] text-ink-400">
              {tab === "image" ? t("describeImage") : t("describeVideo")}
            </label>
            <textarea
              value={prompt}
              onChange={(e) => setPrompt(e.target.value)}
              rows={5}
              placeholder={
                tab === "image"
                  ? locale === "fa"
                    ? "پوستر مینیمال برای یک برند قهوه، پالت مشکی و طلایی…"
                    : "A minimal poster for a coffee brand, black and gold palette…"
                  : locale === "fa"
                    ? "تیزر ۱۲ ثانیه‌ای برای یک اپ هوش مصنوعی، نئون بنفش و ذرات شناور…"
                    : "A 12s teaser for an AI app, violet neon and floating particles…"
              }
              className="textarea !bg-white/[0.02]"
            />
          </div>

          <div>
            <label className="mb-1.5 block text-[10.5px] font-medium uppercase tracking-[0.12em] text-ink-400">
              {locale === "fa" ? "موتور" : "Engine"}
            </label>
            <div className="grid grid-cols-2 gap-1.5">
              <button
                onClick={() => setSource("model")}
                className={cn(
                  "flex items-center justify-center gap-1.5 rounded-lg border px-2 py-2 text-[11px] transition-colors",
                  source === "model" ? "border-violet-400/40 bg-violet-500/10 text-violet-200" : "border-white/[0.08] text-ink-400 hover:text-ink-200"
                )}
              >
                <Sparkles className="size-3.5" /> {locale === "fa" ? "مدل Native" : "Native model"}
              </button>
              <button
                onClick={() => setSource("code")}
                className={cn(
                  "flex items-center justify-center gap-1.5 rounded-lg border px-2 py-2 text-[11px] transition-colors",
                  source === "code" ? "border-cyan-400/40 bg-cyan-500/10 text-cyan-200" : "border-white/[0.08] text-ink-400 hover:text-ink-200"
                )}
              >
                <Code2 className="size-3.5" /> {locale === "fa" ? "موتور کد" : "Code engine"}
              </button>
            </div>
          </div>

          {source === "model" && (
            <div>
              <div className="mb-1.5 flex items-center justify-between">
                <label className="block text-[10.5px] font-medium uppercase tracking-[0.12em] text-ink-400">
                  {tab === "image" ? (locale === "fa" ? "مدل تصویر" : "Image model") : locale === "fa" ? "مدل ویدیو" : "Video model"}
                </label>
                <Link href="/settings" className="text-[9.5px] text-violet-300 hover:underline">
                  {t("syncModels")}
                </Link>
              </div>
              <ModelPicker
                providerId={mediaProviderId}
                model={mediaModel}
                onChange={(p, m) => {
                  setMediaProviderId(p);
                  setMediaModel(m);
                }}
                kinds={[tab]}
                includeDemo={false}
                align="start"
                emptyHint={
                  locale === "fa"
                    ? `هیچ مدل ${tab === "image" ? "تصویر" : "ویدیوی"} همگام‌شده‌ای ندارید. در تنظیمات AnyModel را همگام کنید.`
                    : `No synced ${tab} models yet. Add a key and sync in Settings.`
                }
              />
              {mediaModels.length === 0 ? (
                <p className="mt-2 flex items-start gap-1.5 rounded-lg border border-amber-400/20 bg-amber-400/[0.06] px-2 py-1.5 text-[10px] leading-relaxed text-amber-200/90">
                  <AlertTriangle className="mt-0.5 size-3 shrink-0" />
                  {locale === "fa"
                    ? "مدل Native فعلاً در دسترس نیست؛ خروجی با موتور کد ساخته می‌شود. برای تصویر/ویدیوی واقعی، AnyModel را در تنظیمات همگام کنید."
                    : "No native media model is available yet. Generation will use the code engine until you sync one in Settings."}
                </p>
              ) : (
                <p className="mt-2 text-[10px] leading-relaxed text-ink-400">
                  {locale === "fa"
                    ? "مدل از کاتالوگ واقعی provider انتخاب می‌شود؛ اگر مدیا پشتیبانی نکند، خودکار به موتور کد برمی‌گردد."
                    : "Chosen from the live provider catalog. If the model rejects media, Darli falls back to the code engine."}
                </p>
              )}
            </div>
          )}

          {tab === "image" ? (
            <div>
              <label className="mb-1.5 block text-[10.5px] font-medium uppercase tracking-[0.12em] text-ink-400">{t("aspect")}</label>
              <div className="flex gap-1.5">
                {(["square", "landscape", "portrait"] as const).map((a) => (
                  <button
                    key={a}
                    onClick={() => setAspect(a)}
                    className={cn(
                      "flex-1 rounded-lg border px-2 py-1.5 text-[11px] capitalize transition-colors",
                      aspect === a ? "border-violet-400/40 bg-violet-500/10 text-violet-200" : "border-white/[0.08] text-ink-400 hover:text-ink-200"
                    )}
                  >
                    {t(a)}
                  </button>
                ))}
              </div>
            </div>
          ) : (
            <div className="rounded-lg border border-white/[0.07] bg-white/[0.02] px-2.5 py-2 text-[10.5px] leading-relaxed text-ink-400">
              {t("recordingTip")}
            </div>
          )}

          <button onClick={generate} disabled={busy || !prompt.trim()} className="btn btn-primary w-full justify-center !py-2.5">
            {busy ? <Loader2 className="size-4 animate-spin" /> : <Wand2 className="size-4" />}
            {busy
              ? locale === "fa" ? "در حال ساخت…" : "Generating…"
              : tab === "video" && source === "model"
                ? locale === "fa" ? "ساخت ویدیو (۱ تا ۳ دقیقه)" : "Generate video (1–3 min)"
                : t("generate")}
          </button>

          {engine && (
            <div className="rounded-lg border border-white/[0.07] bg-white/[0.02] px-2.5 py-2">
              <p className="flex items-center gap-1.5 text-[10.5px] text-ink-300">
                <Sparkles className="size-3 text-violet-300" /> {engine}
              </p>
              {note && <p className="mt-1 text-[10px] leading-relaxed text-ink-400">{note}</p>}
            </div>
          )}

          <div className="mt-auto flex flex-wrap gap-1.5 border-t border-white/[0.06] pt-3">
            {tab === "image" && (
              <button onClick={exportPng} disabled={!imageSrc} className="btn !py-1.5 !text-[11px]">
                <Download className="size-3.5" /> {t("exportPng")}
              </button>
            )}
            {tab === "video" && (nativeVideoUrl ? (
              <a href={nativeVideoUrl} target="_blank" rel="noopener noreferrer" className="btn !py-1.5 !text-[11px]">
                <ExternalLink className="size-3.5" /> {locale === "fa" ? "باز کردن MP4" : "Open MP4"}
              </a>
            ) : (
              <button onClick={recording ? stopRecording : startRecording} disabled={!appliedCode} className={cn("btn !py-1.5 !text-[11px]", recording && "border-rose-400/40 bg-rose-500/15 text-rose-200")}>
                {recording ? <Square className="size-3 fill-current" /> : <Play className="size-3.5" />}
                {recording ? `${t("stopRecording")} · ${elapsed}s` : t("record")}
              </button>
            ))}
            <button onClick={saveToWorkspace} disabled={!appliedCode && !mediaUrl} className="btn !py-1.5 !text-[11px]">
              <Save className="size-3.5" /> {t("save")}
            </button>
            <button onClick={downloadCode} disabled={!appliedCode && !mediaUrl} className="btn !py-1.5 !text-[11px]">
              <Download className="size-3.5" /> {nativeVideoUrl ? "MP4" : tab === "image" ? (native ? "PNG" : "SVG") : "HTML"}
            </button>
          </div>
        </div>

        <div className="panel flex min-h-[420px] flex-col overflow-hidden rounded-2xl lg:h-full lg:min-h-0">
          <div className="flex items-center justify-between border-b border-white/[0.06] px-3 py-2">
            <span className="flex items-center gap-2 text-[11px] text-ink-300">
              <span className="size-1.5 rounded-full bg-emerald-400" /> {t("preview")}
              {recording && <span className="ms-2 flex items-center gap-1 text-rose-300"><span className="size-1.5 animate-pulse rounded-full bg-rose-400" /> REC {elapsed}s</span>}
            </span>
            <button onClick={() => setShowCode((v) => !v)} className="flex items-center gap-1 rounded-md px-1.5 py-1 text-[10.5px] text-ink-400 hover:bg-white/[0.06] hover:text-ink-100">
              <Code2 className="size-3" /> {t("code")}
            </button>
          </div>
          <div className="relative flex min-h-0 flex-1 items-center justify-center overflow-auto bg-[radial-gradient(circle_at_50%_40%,#12121c,#07070c_70%)] p-4">
            {!appliedCode && !nativeVideoUrl && !nativeImageUrl ? (
              <div className="max-w-sm text-center">
                <div className="mx-auto mb-3 grid size-12 place-items-center rounded-2xl border border-white/[0.08] bg-white/[0.03]">
                  {tab === "image" ? <ImageIcon className="size-5 text-cyan-300" /> : <Film className="size-5 text-rose-300" />}
                </div>
                <p className="text-[13px] font-medium text-ink-200">{locale === "fa" ? "هنوز چیزی ساخته نشده" : "Nothing rendered yet"}</p>
                <p className="mt-1 text-[11.5px] leading-relaxed text-ink-400">
                  {locale === "fa" ? "یک توصیف بنویسید و «بساز» را بزنید. نتیجه با کد ساخته می‌شود و قابل دانلود است." : "Describe an idea and hit Generate. The result is real code you can export."}
                </p>
              </div>
            ) : tab === "image" && imageSrc ? (
              <img src={imageSrc} alt={prompt} className="max-h-[70vh] w-auto max-w-full rounded-xl border border-white/[0.08] shadow-[0_30px_80px_-30px_rgba(0,0,0,.9)]" />
            ) : nativeVideoUrl ? (
              <video
                src={nativeVideoUrl}
                controls
                autoPlay
                loop
                playsInline
                className="aspect-video w-full max-w-[900px] rounded-xl border border-white/[0.08] bg-black"
              />
            ) : tab === "video" && appliedCode ? (
              <iframe
                ref={iframeRef}
                key={appliedCode}
                title="video-preview"
                srcDoc={appliedCode}
                sandbox="allow-scripts allow-same-origin"
                className="aspect-video w-full max-w-[900px] rounded-xl border border-white/[0.08] bg-black"
              />
            ) : (
              <p className="text-[11.5px] text-ink-400">Preview unavailable</p>
            )}
          </div>
        </div>
      </div>

      {showCode && (
        <div className="panel mt-4 rounded-2xl p-3">
          <div className="mb-2 flex items-center justify-between">
            <span className="flex items-center gap-1.5 text-[11px] text-ink-300"><Code2 className="size-3.5" /> {t("code")}</span>
            <button onClick={() => setAppliedCode(code)} className="btn !py-1 !text-[10.5px]">
              <Play className="size-3" /> {t("render")}
            </button>
          </div>
          <textarea
            value={code}
            onChange={(e) => setCode(e.target.value)}
            spellCheck={false}
            className="scroll h-64 w-full resize-y rounded-xl border border-white/10 bg-black/40 p-3 font-mono text-[11px] leading-relaxed text-ink-200 outline-none focus:border-violet-400/40"
          />
          <p className="mt-1.5 text-[10px] text-ink-400">{t("renderHint")}</p>
        </div>
      )}

      {appliedCode && (
        <details className="panel mt-4 rounded-2xl px-4 py-3">
          <summary className="cursor-pointer text-[11.5px] text-ink-300">{t("code")} · {appliedCode.split("\n").length} lines</summary>
          <div className="mt-2">
            <CodeBlock code={appliedCode} language={tab === "image" ? "svg" : "html"} />
          </div>
        </details>
      )}
    </PageShell>
  );
}
