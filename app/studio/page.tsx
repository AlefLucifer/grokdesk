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
  RefreshCw,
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
import type { ProviderInfo, StudioJob } from "@/lib/types";
import { useToast } from "@/components/toast";
import { PageHeader, PageShell } from "@/components/page-header";
import { ModelPicker } from "@/components/model-picker";
import { CodeBlock } from "@/components/markdown";
import { cn, downloadBlob } from "@/lib/utils";
import { workspaceObjectUrl } from "@/lib/client/media";

export default function StudioPage() {
  const { t, locale } = useI18n();
  const toast = useToast();
  const { providerId, model, dailyTokenBudget, set } = usePrefs();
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
  const [job, setJob] = useState<StudioJob | null>(null);
  const [jobState, setJobState] = useState("");
  const [jobSeconds, setJobSeconds] = useState(0);
  const [savedPath, setSavedPath] = useState("");
  const [syncing, setSyncing] = useState(false);
  const [manualModel, setManualModel] = useState("");
  const iframeRef = useRef<HTMLIFrameElement>(null);
  const recorderRef = useRef<MediaRecorder | null>(null);
  const timerRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const chunksRef = useRef<Blob[]>([]);
  const autoStopRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const jobPollRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const jobStartRef = useRef(0);
  const mountedRef = useRef(true);
  const mediaBlobRef = useRef("");
  const resumeRef = useRef(false);
  const autoSyncedRef = useRef(false);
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

  const keyProviders = useMemo(
    () => (providerData?.providers ?? []).filter((p) => p.id !== "demo" && p.hasKey && p.enabled),
    [providerData]
  );

  const applyJob = (finished: StudioJob) => {
    const r = finished.result;
    if (!r) return;
    setJob(finished);
    setJobState("done");
    setTab(finished.kind);
    setPrompt(finished.prompt);
    setAspect(finished.aspect);
    setSource(finished.source);
    setMediaProviderId(finished.mediaProviderId || "");
    setMediaModel(finished.mediaModel || "");
    setCode(r.code || "");
    setAppliedCode(r.code || "");
    setNative(Boolean(r.native));
    setEngine(r.engine);
    setNote(r.note || "");
    setSavedPath(r.filePath || "");
    setMediaUrl(r.url || "");
    if (r.filePath && (r.mediaKind || /\.(png|jpe?g|webp|gif|svg|mp4|webm)$/i.test(r.filePath))) {
      void workspaceObjectUrl(r.filePath)
        .then((url) => {
          if (!mountedRef.current) {
            URL.revokeObjectURL(url);
            return;
          }
          if (mediaBlobRef.current) URL.revokeObjectURL(mediaBlobRef.current);
          mediaBlobRef.current = url;
          setMediaUrl(url);
          if (r.mediaKind === "video") setNative(true);
        })
        .catch((err) => setNote(`${r.note ? `${r.note} ` : ""}${(err as Error).message}`));
    }
  };

  const pollJob = async (id: string) => {
    if (!mountedRef.current) return;
    try {
      const data = await api<{ job: StudioJob }>(`/api/studio/jobs/${id}`);
      if (!mountedRef.current) return;
      const next = data.job;
      setJob(next);
      setJobState(next.status);
      if (next.status === "done") {
        applyJob(next);
        setBusy(false);
        localStorage.setItem("gd.studioJob", id);
        toast(locale === "fa" ? "ساخته شد و ذخیره شد" : "Generated and saved", "success");
        return;
      }
      if (next.status === "error") {
        setBusy(false);
        setNote(next.error || "Generation failed");
        toast(next.error || "Generation failed", "error");
        return;
      }
    } catch (err) {
      if (!mountedRef.current) return;
      if (/not found/i.test((err as Error).message)) {
        localStorage.removeItem("gd.studioJob");
        setBusy(false);
        setJobState("");
        return;
      }
      setJobState("retrying");
    }
    jobPollRef.current = setTimeout(() => void pollJob(id), 1600);
  };

  useEffect(() => {
    mountedRef.current = true;
    if (!resumeRef.current) {
      resumeRef.current = true;
      const last = localStorage.getItem("gd.studioJob");
      if (last) {
        setBusy(true);
        setJobState("recovering");
        void pollJob(last);
      }
    }
    return () => {
      mountedRef.current = false;
      if (timerRef.current) clearInterval(timerRef.current);
      if (autoStopRef.current) clearTimeout(autoStopRef.current);
      if (jobPollRef.current) clearTimeout(jobPollRef.current);
      if (recorderRef.current?.state === "recording") recorderRef.current.stop();
      if (mediaBlobRef.current) URL.revokeObjectURL(mediaBlobRef.current);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!busy) return;
    jobStartRef.current = Date.now();
    setJobSeconds(0);
    const timer = setInterval(() => setJobSeconds(Math.floor((Date.now() - jobStartRef.current) / 1000)), 1000);
    return () => clearInterval(timer);
  }, [busy]);

  const generate = async () => {
    if (!prompt.trim() || busy) return;
    setBusy(true);
    setJobState("queued");
    setNote("");
    setEngine("");
    setCode("");
    setAppliedCode("");
    setNative(false);
    setSavedPath("");
    setMediaUrl("");
    if (mediaBlobRef.current) {
      URL.revokeObjectURL(mediaBlobRef.current);
      mediaBlobRef.current = "";
    }
    try {
      const data = await api<{ job: StudioJob }>("/api/studio/jobs", {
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
          dailyTokenBudget: dailyTokenBudget ?? 1000000,
        }),
      });
      setJob(data.job);
      localStorage.setItem("gd.studioJob", data.job.id);
      void pollJob(data.job.id);
    } catch (err) {
      setBusy(false);
      setJobState("error");
      toast((err as Error).message, "error");
    }
  };

  const syncMedia = async () => {
    if (syncing) return;
    const targets = keyProviders;
    if (!targets.length) {
      toast(locale === "fa" ? "اول کلید provider را در تنظیمات ذخیره کنید" : "Save a provider API key in Settings first", "error");
      return;
    }
    setSyncing(true);
    const errors: string[] = [];
    await Promise.all(
      targets.map(async (p) => {
        try {
          await api("/api/providers", { method: "POST", body: JSON.stringify({ action: "sync", id: p.id }) });
        } catch (err) {
          errors.push(`${p.name}: ${(err as Error).message}`);
        }
      })
    );
    try {
      const fresh = await api<{ providers: ProviderInfo[] }>("/api/providers");
      const choices = fresh.providers
        .filter((p) => p.id !== "demo" && p.hasKey && p.enabled)
        .flatMap((p) => p.models.filter((m) => (m.kind ?? "chat") === tab).map((m) => ({ provider: p, model: m })));
      if (choices.length) {
        setMediaProviderId(choices[0].provider.id);
        setMediaModel(choices[0].model.id);
      }
      void refreshProviders();
      toast(
        errors.length
          ? `${locale === "fa" ? "همگام‌سازی ناقص" : "Partial sync"}: ${errors[0]}`
          : locale === "fa"
            ? `${choices.length} مدل ${tab === "image" ? "تصویر" : "ویدیو"} پیدا شد`
            : `${choices.length} ${tab} model${choices.length === 1 ? "" : "s"} found`,
        errors.length ? "error" : "success"
      );
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setSyncing(false);
    }
  };

  useEffect(() => {
    if (!providerData || autoSyncedRef.current || syncing) return;
    const unsynced = keyProviders.filter((p) => !p.models.length);
    if (!unsynced.length) return;
    autoSyncedRef.current = true;
    void syncMedia();
    // Only the first catalog load should auto-sync; afterwards the user is in control.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [providerData, syncing]);

  const saveToWorkspace = async () => {
    if (savedPath) {
      toast(`${t("saved")} · ${savedPath}`, "success");
      return;
    }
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
            setSavedPath("");
            setJobState("");
            setMediaUrl("");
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
            setSavedPath("");
            setJobState("");
            setMediaUrl("");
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
                <div className="flex items-center gap-2">
                  <button
                    onClick={() => void syncMedia()}
                    disabled={syncing || !keyProviders.length}
                    className="flex items-center gap-1 text-[9.5px] text-violet-300 hover:underline disabled:opacity-50"
                  >
                    <RefreshCw className={cn("size-2.5", syncing && "animate-spin")} />
                    {locale === "fa" ? "همگام‌سازی" : "Sync now"}
                  </button>
                  <Link href="/settings" className="text-[9.5px] text-ink-400 hover:text-ink-200">
                    {t("settings")}
                  </Link>
                </div>
              </div>
              <ModelPicker
                key={`media-${tab}-${mediaModels.length}`}
                providerId={mediaProviderId}
                model={mediaModel}
                onChange={(p, m) => {
                  setMediaProviderId(p);
                  setMediaModel(m);
                }}
                kinds={[tab]}
                includeDemo={false}
                allowCustom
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
                    ? "مدل Native فعلاً در دسترس نیست؛ خروجی با موتور کد ساخته می‌شود. AnyModel را همگام کنید یا شناسه مدل را دستی وارد کنید."
                    : "No native media model yet. Sync in Settings or enter a model id manually."}
                </p>
              ) : (
                <p className="mt-2 text-[10px] leading-relaxed text-ink-400">
                  {locale === "fa"
                    ? "مدل از کاتالوگ واقعی provider انتخاب می‌شود. رندرها حدود ۱ مگاپیکسل‌اند و بعد از timeout دوباره ارسال نمی‌شوند (ممکن است provider همان رندر را حساب کرده باشد)."
                    : "Chosen from the live provider catalog. Renders are capped near 1MP and are not retried after a timeout — the provider may already have billed that render."}
                </p>
              )}
              {mediaModels.length === 0 && (
                <div className="mt-2 space-y-1.5 rounded-lg border border-white/[0.08] bg-white/[0.02] p-2">
                  <div className="flex flex-wrap gap-1.5">
                    <select
                      value={mediaProviderId}
                      onChange={(e) => setMediaProviderId(e.target.value)}
                      className="min-w-0 flex-1 rounded-md border border-white/10 bg-[#0b0b12] px-2 py-1 text-[10px] text-ink-200 outline-none"
                      aria-label={locale === "fa" ? "ارائه‌دهنده" : "Provider"}
                    >
                      <option value="">{locale === "fa" ? "provider…" : "provider…"}</option>
                      {keyProviders.map((p) => (
                        <option key={p.id} value={p.id}>{p.name}</option>
                      ))}
                    </select>
                    <input
                      value={manualModel}
                      onChange={(e) => setManualModel(e.target.value)}
                      placeholder="xai/grok-imagine-image"
                      className="min-w-0 flex-[1.4] rounded-md border border-white/10 bg-[#0b0b12] px-2 py-1 font-mono text-[10px] text-ink-200 outline-none placeholder:text-ink-500"
                      aria-label={locale === "fa" ? "شناسه مدل" : "Model id"}
                    />
                  </div>
                  <button
                    onClick={() => {
                      if (!manualModel.trim()) return;
                      if (!mediaProviderId && keyProviders[0]) setMediaProviderId(keyProviders[0].id);
                      setMediaModel(manualModel.trim());
                    }}
                    disabled={!manualModel.trim() || !keyProviders.length}
                    className="btn w-full justify-center !py-1 !text-[10px] disabled:opacity-50"
                  >
                    {locale === "fa" ? "استفاده از این مدل" : "Use this model"}
                  </button>
                </div>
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
              ? jobState === "queued" || jobState === "recovering"
                ? locale === "fa" ? "در صف ساخت…" : "Queued…"
                : locale === "fa" ? `در حال ساخت… ${jobSeconds}s` : `Generating… ${jobSeconds}s`
              : tab === "video" && source === "model"
                ? locale === "fa" ? "ساخت ویدیو (۱ تا ۳ دقیقه)" : "Generate video (1–3 min)"
                : t("generate")}
          </button>
          {busy && (
            <p className="rounded-lg border border-violet-400/20 bg-violet-500/[0.06] px-2.5 py-2 text-[10px] leading-relaxed text-violet-200/90">
              {locale === "fa"
                ? "این کار در پس‌زمینه ادامه پیدا می‌کند. می‌توانید صفحه را ببندید؛ وقتی برگردید نتیجه همین‌جا برمی‌گردد."
                : "This job runs in the background. You can leave the page — the result is restored when you return."}
            </p>
          )}

          {engine && (
            <div className="rounded-lg border border-white/[0.07] bg-white/[0.02] px-2.5 py-2">
              <p className="flex items-center gap-1.5 text-[10.5px] text-ink-300">
                <Sparkles className="size-3 text-violet-300" /> {engine}
              </p>
              {note && <p className="mt-1 text-[10px] leading-relaxed text-ink-400">{note}</p>}
              {savedPath && (
                <p className="mt-1 truncate font-mono text-[9.5px] text-emerald-300/80" title={savedPath}>
                  ✓ {savedPath}
                </p>
              )}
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
