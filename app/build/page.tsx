"use client";

import { useMemo, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import {
  ArrowRight,
  Check,
  Code2,
  Download,
  ExternalLink,
  Gamepad2,
  Layers,
  Loader2,
  Package,
  ShieldCheck,
  Smartphone,
  Sparkles,
  Wand2,
} from "lucide-react";
import { PageHeader, PageShell } from "@/components/page-header";
import { useToast } from "@/components/toast";
import { api, accessHeader, sessionId } from "@/lib/client/api";
import { useI18n } from "@/lib/i18n";
import { cn } from "@/lib/utils";

interface TemplateMeta {
  id: string;
  name: string;
  kind: "app" | "game";
  stack: string;
  description: string;
  tags: string[];
  accent: string;
  fileCount: number;
  build: string[];
  skillRepo?: string;
  skillLabel?: string;
}

const TEMPLATES: TemplateMeta[] = [
  {
    id: "expo-app",
    name: "Expo mobile app",
    kind: "app",
    stack: "React Native · Expo · TypeScript",
    description: "A polished task app with native inputs, dark UI and EAS-ready config. The fastest route to a signed APK.",
    tags: ["Android", "iOS", "EAS", "APK"],
    accent: "from-violet-500/20 to-fuchsia-500/5 text-violet-300",
    fileCount: 6,
    build: ["npm install", "npx expo start", "npx eas-cli build -p android --profile preview"],
    skillRepo: "awesome-skills/mobile-app-design",
    skillLabel: "Install mobile app design skill",
  },
  {
    id: "flutter-app",
    name: "Flutter app",
    kind: "app",
    stack: "Flutter · Dart · Material 3",
    description: "Material 3 dark app with real state. One command produces a release APK.",
    tags: ["Android", "iOS", "APK", "Material 3"],
    accent: "from-sky-500/20 to-cyan-500/5 text-sky-300",
    fileCount: 4,
    build: ["flutter pub get", "flutter run", "flutter build apk --release"],
    skillRepo: "awesome-skills/mobile-app-design",
    skillLabel: "Install mobile app design skill",
  },
  {
    id: "capacitor-pwa",
    name: "Capacitor PWA",
    kind: "app",
    stack: "HTML · CSS · JS · Capacitor",
    description: "Installable offline PWA with a native Android wrapper. No framework, no build step.",
    tags: ["PWA", "Android", "Offline", "APK"],
    accent: "from-emerald-500/20 to-teal-500/5 text-emerald-300",
    fileCount: 8,
    build: ["npm install", "npx cap add android", "npx cap open android → Build APK"],
    skillRepo: "awesome-skills/mobile-app-design",
    skillLabel: "Install mobile app design skill",
  },
  {
    id: "kotlin-compose",
    name: "Kotlin Compose",
    kind: "app",
    stack: "Kotlin · Jetpack Compose",
    description: "Native Android skeleton with Gradle Kotlin DSL, Compose UI and a launcher activity.",
    tags: ["Native", "Compose", "Gradle", "APK"],
    accent: "from-orange-500/20 to-amber-500/5 text-orange-300",
    fileCount: 7,
    build: ["Open in Android Studio", "Gradle sync", "Build → Generate Signed APK"],
    skillRepo: "awesome-skills/mobile-app-design",
    skillLabel: "Install mobile app design skill",
  },
  {
    id: "canvas-game",
    name: "Canvas arcade game",
    kind: "game",
    stack: "HTML5 Canvas · JS · zero dependencies",
    description: "A complete portrait jump game with touch controls, particles, score and local best. Wrap with Capacitor for APK.",
    tags: ["Touch", "60fps", "APK", "Playable"],
    accent: "from-rose-500/20 to-orange-500/5 text-rose-300",
    fileCount: 5,
    build: ["npx serve .", "Play in browser", "npx cap add android → Build APK"],
    skillRepo: "AlefLucifer/awesome-gamedev-agent-skills",
    skillLabel: "Install 82 game-dev skills",
  },
  {
    id: "godot-game",
    name: "Godot 4 game",
    kind: "game",
    stack: "Godot 4 · GDScript",
    description: "Portrait Godot scene with procedural obstacles and touch input, export-ready for Android.",
    tags: ["Godot", "GDScript", "Android", "Export"],
    accent: "from-indigo-500/20 to-violet-500/5 text-indigo-300",
    fileCount: 4,
    build: ["Import in Godot 4.3+", "Install Android export templates", "Project → Export → APK"],
    skillRepo: "AlefLucifer/awesome-gamedev-agent-skills",
    skillLabel: "Install 82 game-dev skills",
  },
];

export default function BuildPage() {
  const { locale } = useI18n();
  const toast = useToast();
  const router = useRouter();
  const [kind, setKind] = useState<"app" | "game">("app");
  const [selected, setSelected] = useState(TEMPLATES[0].id);
  const [name, setName] = useState("Nova Tasks");
  const [busy, setBusy] = useState(false);
  const [installing, setInstalling] = useState<string | null>(null);
  const [created, setCreated] = useState<{ name: string; slug: string; prefix: string; files: string[] } | null>(null);
  const [downloading, setDownloading] = useState(false);

  const shown = useMemo(() => TEMPLATES.filter((t) => t.kind === kind), [kind]);
  const template = TEMPLATES.find((t) => t.id === selected && t.kind === kind) ?? shown[0];

  const create = async () => {
    if (!template || busy) return;
    setBusy(true);
    try {
      const data = await api<{ ok: boolean; name: string; slug: string; prefix: string; files: string[] }>("/api/scaffold", {
        method: "POST",
        body: JSON.stringify({ template: template.id, name }),
      });
      setCreated({ name: data.name, slug: data.slug, prefix: data.prefix, files: data.files });
      toast(`${data.files.length} files created in ${data.prefix}`, "success");
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setBusy(false);
    }
  };

  const installSkill = async (repo: string) => {
    if (installing) return;
    setInstalling(repo);
    try {
      const data = await api<{ message: string; installed?: string[] }>("/api/skills", {
        method: "POST",
        body: JSON.stringify({ action: "install-github", repo }),
      });
      toast(data.message, "success");
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setInstalling(null);
    }
  };

  const askAgent = () => {
    if (!template) return;
    const target = created?.prefix || `projects/${template.id}`;
    sessionStorage.setItem(
      "gd.codePrompt",
      `Build and polish the ${template.name} project in ${target}. Read the files first, then implement the next milestone: a complete, production-quality experience with real interactions, responsive layout, accessibility and a clean README. Verify what you can and tell me exactly how to build the APK.`
    );
    router.push("/code");
  };

  const downloadZip = async () => {
    setDownloading(true);
    try {
      const res = await fetch("/api/workspace/zip", {
        headers: { "x-gd-session": sessionId(), ...accessHeader() },
        cache: "no-store",
      });
      if (!res.ok) throw new Error(`ZIP failed (${res.status})`);
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url;
      a.download = "darli-workspace.zip";
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 2000);
    } catch (err) {
      toast((err as Error).message, "error");
    } finally {
      setDownloading(false);
    }
  };

  return (
    <PageShell wide>
      <PageHeader
        icon={<Smartphone className="size-4" />}
        title={locale === "fa" ? "ساخت اپ و بازی" : "Build apps & games"}
        subtitle={
          locale === "fa"
            ? "پروژهٔ واقعی موبایل یا بازی بسازید، در دارلی کد تکمیل کنید و APK بگیرید — بدون کدنویسی اولیه."
            : "Scaffold a real mobile app or game, finish it in Darli Code, and ship an APK — no setup required."
        }
        actions={
          <div className="flex flex-wrap gap-2">
            <button onClick={downloadZip} disabled={downloading} className="btn !py-1.5 !text-[11px]">
              {downloading ? <Loader2 className="size-3.5 animate-spin" /> : <Download className="size-3.5" />}
              {locale === "fa" ? "دانلود ZIP" : "Workspace ZIP"}
            </button>
            <Link href="/code" className="btn btn-primary !py-1.5 !text-[11px]">
              <Code2 className="size-3.5" /> Darli Code
            </Link>
          </div>
        }
      />

      <div className="mb-4 flex w-fit rounded-xl border border-white/[0.08] bg-white/[0.02] p-1">
        {([
          { id: "app" as const, label: locale === "fa" ? "اپ موبایل" : "Mobile apps", icon: Smartphone },
          { id: "game" as const, label: locale === "fa" ? "بازی موبایل" : "Mobile games", icon: Gamepad2 },
        ]).map((tab) => (
          <button
            key={tab.id}
            onClick={() => {
              setKind(tab.id);
              setSelected(TEMPLATES.find((t) => t.kind === tab.id)!.id);
              setCreated(null);
            }}
            className={cn(
              "flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-[12px] transition-colors",
              kind === tab.id ? "bg-white/[0.08] text-ink-100" : "text-ink-400 hover:text-ink-200"
            )}
          >
            <tab.icon className="size-3.5" /> {tab.label}
          </button>
        ))}
      </div>

      <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
        {shown.map((item) => {
          const active = item.id === template?.id;
          const Icon = item.kind === "game" ? Gamepad2 : Smartphone;
          return (
            <button
              key={item.id}
              onClick={() => {
                setSelected(item.id);
                setCreated(null);
              }}
              className={cn(
                "panel group relative overflow-hidden rounded-2xl p-4 text-start transition-all",
                active ? "border-violet-400/40 ring-1 ring-violet-400/20" : "hover:-translate-y-0.5 hover:border-white/[0.14]"
              )}
            >
              <div className={cn("mb-3 grid size-9 place-items-center rounded-xl bg-gradient-to-br ring-1 ring-white/10", item.accent)}>
                <Icon className="size-4" />
              </div>
              <div className="flex items-center gap-2">
                <h3 className="text-[13.5px] font-semibold text-ink-100">{item.name}</h3>
                {active && <Check className="size-3.5 text-violet-300" />}
              </div>
              <p className="mt-1 text-[11px] leading-relaxed text-ink-400">{item.description}</p>
              <div className="mt-3 flex flex-wrap gap-1">
                {item.tags.map((tag) => (
                  <span key={tag} className="rounded-md border border-white/[0.07] bg-white/[0.03] px-1.5 py-0.5 text-[9px] text-ink-400">
                    {tag}
                  </span>
                ))}
              </div>
              <p className="mt-3 flex items-center gap-1 text-[9.5px] text-ink-400/70">
                <Layers className="size-3" /> {item.stack} · {item.fileCount} files
              </p>
            </button>
          );
        })}
      </div>

      {template && (
        <div className="mt-5 grid gap-4 lg:grid-cols-[minmax(0,1.15fr)_minmax(0,.85fr)]">
          <div className="panel rounded-2xl p-4">
            <div className="flex flex-wrap items-end justify-between gap-3">
              <div>
                <p className="text-[9.5px] font-medium uppercase tracking-[0.16em] text-ink-400">{locale === "fa" ? "پروژهٔ جدید" : "New project"}</p>
                <h2 className="mt-1 text-[16px] font-semibold text-ink-100">{template.name}</h2>
              </div>
              <span className="chip !py-1 text-[10px]">{template.stack}</span>
            </div>
            <label className="mt-4 block text-[10.5px] font-medium uppercase tracking-[0.12em] text-ink-400">
              {locale === "fa" ? "نام پروژه" : "Project name"}
            </label>
            <input
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="mt-1.5 h-10 w-full rounded-xl border border-white/10 bg-white/[0.03] px-3 text-[13px] text-ink-100 outline-none focus:border-violet-400/40"
              placeholder="Nova Tasks"
            />
            <div className="mt-3 flex flex-wrap gap-2">
              <button onClick={create} disabled={busy || !name.trim()} className="btn btn-primary !py-2 !text-[12px]">
                {busy ? <Loader2 className="size-4 animate-spin" /> : <Package className="size-4" />}
                {busy ? (locale === "fa" ? "در حال ساخت…" : "Creating…") : locale === "fa" ? "ساخت فایل‌های شروع" : "Create starter files"}
              </button>
              <button onClick={askAgent} className="btn !py-2 !text-[12px]">
                <Wand2 className="size-4" /> {locale === "fa" ? "تکمیل با ایجنت" : "Finish with agent"}
              </button>
              {template.skillRepo && (
                <button
                  onClick={() => installSkill(template.skillRepo!)}
                  disabled={Boolean(installing)}
                  className="btn !py-2 !text-[12px]"
                  title={template.skillRepo}
                >
                  {installing === template.skillRepo ? <Loader2 className="size-4 animate-spin" /> : <Sparkles className="size-4" />}
                  {template.skillLabel}
                </button>
              )}
            </div>

            {created ? (
              <div className="mt-4 rounded-xl border border-emerald-400/20 bg-emerald-400/[0.06] p-3">
                <p className="flex items-center gap-1.5 text-[12px] font-medium text-emerald-200">
                  <Check className="size-3.5" /> {created.files.length} files created · <span className="font-mono text-[10.5px]">{created.prefix}</span>
                </p>
                <div className="mt-2 flex flex-wrap gap-1.5">
                  {created.files.slice(0, 12).map((file) => (
                    <span key={file} className="rounded-md bg-black/30 px-1.5 py-0.5 font-mono text-[9px] text-ink-300">
                      {file.slice(created.prefix.length)}
                    </span>
                  ))}
                </div>
                <div className="mt-3 flex flex-wrap gap-2">
                  <Link href="/code" className="btn btn-primary !py-1.5 !text-[11px]">
                    <Code2 className="size-3.5" /> {locale === "fa" ? "باز کردن در دارلی کد" : "Open in Darli Code"}
                    <ArrowRight className="size-3.5 rtl:rotate-180" />
                  </Link>
                  <button onClick={askAgent} className="btn !py-1.5 !text-[11px]">
                    <Wand2 className="size-3.5" /> {locale === "fa" ? "گفتن به ایجنت" : "Send to agent"}
                  </button>
                  <button onClick={downloadZip} className="btn !py-1.5 !text-[11px]">
                    <Download className="size-3.5" /> ZIP
                  </button>
                </div>
              </div>
            ) : (
              <p className="mt-3 text-[10.5px] leading-relaxed text-ink-400">
                {locale === "fa"
                  ? "فایل‌ها در فضای کاری ذخیره می‌شوند؛ بعد از ساخت می‌توانید در دارلی کد ویرایش کنید یا ZIP بگیرید."
                  : "Files land in your workspace. Edit them in Darli Code, ask the agent to finish the build, or export a ZIP."}
              </p>
            )}
          </div>

          <div className="panel rounded-2xl p-4">
            <p className="text-[9.5px] font-medium uppercase tracking-[0.16em] text-ink-400">{locale === "fa" ? "مسیر APK" : "APK path"}</p>
            <ol className="mt-3 space-y-2.5">
              {template.build.map((step, i) => (
                <li key={step} className="flex items-start gap-2.5 text-[11.5px] leading-relaxed text-ink-300">
                  <span className="mt-0.5 grid size-5 shrink-0 place-items-center rounded-md border border-white/10 bg-white/[0.04] text-[9.5px] text-violet-300">
                    {i + 1}
                  </span>
                  <span className="font-mono text-[10.5px]">{step}</span>
                </li>
              ))}
            </ol>
            <div className="mt-4 rounded-xl border border-white/[0.07] bg-white/[0.02] p-3">
              <p className="flex items-center gap-1.5 text-[11px] font-medium text-ink-200">
                <ShieldCheck className="size-3.5 text-emerald-300" /> {locale === "fa" ? "قبل از انتشار" : "Before you ship"}
              </p>
              <ul className="mt-2 space-y-1 text-[10px] leading-relaxed text-ink-400">
                <li>• Unique application id + version code for every upload.</li>
                <li>• Sign with a keystore you own; never commit it.</li>
                <li>• Test on a real device, portrait + large font + dark mode.</li>
                <li>• Play Store needs an AAB; sideloading can use the APK.</li>
              </ul>
            </div>
            <a
              href="https://docs.expo.dev/build/setup/"
              target="_blank"
              rel="noopener noreferrer"
              className="mt-3 inline-flex items-center gap-1 text-[10.5px] text-violet-300 hover:underline"
            >
              <ExternalLink className="size-3" /> Expo build docs
            </a>
          </div>
        </div>
      )}

      <div className="panel mt-5 rounded-2xl p-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <p className="text-[9.5px] font-medium uppercase tracking-[0.16em] text-ink-400">{locale === "fa" ? "مهارت‌های طراحی" : "Design & game skills"}</p>
            <h3 className="mt-1 text-[14px] font-semibold text-ink-100">Teach the agent how to ship mobile products</h3>
            <p className="mt-1 max-w-[70ch] text-[11px] leading-relaxed text-ink-400">
              Install the game-dev pack (82 skills for Godot, Unity, Phaser, three.js and more) and the mobile app design pack (iOS/Android, accessibility, React Native).
              Enabled skills inject into every Darli Code run.
            </p>
          </div>
          <Link href="/skills" className="btn !py-1.5 !text-[11px]">
            <Sparkles className="size-3.5" /> Skills library
          </Link>
        </div>
        <div className="mt-3 grid gap-2 sm:grid-cols-2">
          {[
            { repo: "AlefLucifer/awesome-gamedev-agent-skills", label: "Game dev · 82 skills", note: "Godot, Unity, Unreal, Bevy, Phaser, three.js, Roblox + Game Loop" },
            { repo: "awesome-skills/mobile-app-design", label: "Mobile app design", note: "iOS + Android patterns, accessibility, React Native" },
            { repo: "plugin87/ux-ui-agent-skills", label: "UX/UI design systems", note: "DTCG tokens, WCAG 2.2, 52 build gates" },
            { repo: "muratcankoylan/Agent-Skills-for-Context-Engineering", label: "Context engineering", note: "Token economy, retrieval, multi-agent context" },
          ].map((pack) => (
            <div key={pack.repo} className="flex items-center justify-between gap-2 rounded-xl border border-white/[0.07] bg-white/[0.02] p-2.5">
              <div className="min-w-0">
                <p className="truncate text-[11.5px] font-medium text-ink-200">{pack.label}</p>
                <p className="truncate text-[9.5px] text-ink-400">{pack.note}</p>
              </div>
              <button
                onClick={() => installSkill(pack.repo)}
                disabled={Boolean(installing)}
                className="btn shrink-0 !py-1 !text-[10px]"
              >
                {installing === pack.repo ? <Loader2 className="size-3 animate-spin" /> : <Download className="size-3" />}
                {locale === "fa" ? "نصب" : "Install"}
              </button>
            </div>
          ))}
        </div>
      </div>
    </PageShell>
  );
}
