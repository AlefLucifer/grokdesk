import type { Mode } from "@/lib/types";

export interface ModeMeta {
  id: Mode;
  label: string;
  labelFa: string;
  short: string;
  shortFa: string;
  description: string;
  descriptionFa: string;
  accent: string;
  ring: string;
}

export const MODES: ModeMeta[] = [
  {
    id: "chat",
    label: "Chat",
    labelFa: "گفتگو",
    short: "Chat",
    shortFa: "گفتگو",
    description: "Fast answers, no tools. Best for writing and thinking out loud.",
    descriptionFa: "پاسخ سریع بدون ابزار؛ مناسب نوشتن و ایده‌پردازی.",
    accent: "text-sky-300",
    ring: "border-sky-400/25 bg-sky-500/10",
  },
  {
    id: "agent",
    label: "Agent",
    labelFa: "ایجنت",
    short: "Agent",
    shortFa: "ایجنت",
    description: "Tools, files, connectors and execution — the full autonomous loop.",
    descriptionFa: "ابزار، فایل، کانکتور و اجرا — حلقهٔ کامل خودکار.",
    accent: "text-violet-300",
    ring: "border-violet-400/30 bg-violet-500/15",
  },
  {
    id: "think",
    label: "Deep Think",
    labelFa: "تفکر عمیق",
    short: "Think",
    shortFa: "تفکر",
    description: "Long-horizon reasoning: alternatives, edge cases, self-checks.",
    descriptionFa: "استدلال طولانی: گزینه‌ها، حالت‌های مرزی و بازبینی.",
    accent: "text-fuchsia-300",
    ring: "border-fuchsia-400/25 bg-fuchsia-500/10",
  },
  {
    id: "search",
    label: "Web Search",
    labelFa: "جست‌وجوی وب",
    short: "Search",
    shortFa: "جست‌وجو",
    description: "Grounded answers from live web results, with source links.",
    descriptionFa: "پاسخ مستند از نتایج زندهٔ وب همراه با منبع.",
    accent: "text-cyan-300",
    ring: "border-cyan-400/25 bg-cyan-500/10",
  },
  {
    id: "deep",
    label: "Deep Find",
    labelFa: "جست‌وجوی عمیق",
    short: "Deep Find",
    shortFa: "عمیق",
    description: "Multi-query research: crawl sources, cross-check, write a cited brief.",
    descriptionFa: "پژوهش چندمرحله‌ای: چند منبع، راستی‌آزمایی و گزارش مستند.",
    accent: "text-teal-300",
    ring: "border-teal-400/25 bg-teal-500/10",
  },
  {
    id: "google",
    label: "Google Search",
    labelFa: "جست‌وجوی گوگل",
    short: "Google",
    shortFa: "گوگل",
    description: "Google Programmable Search grounded mode. Needs GOOGLE_API_KEY + GOOGLE_CSE_ID.",
    descriptionFa: "حالت گوگل با Programmable Search؛ نیازمند GOOGLE_API_KEY و GOOGLE_CSE_ID.",
    accent: "text-amber-300",
    ring: "border-amber-400/25 bg-amber-500/10",
  },
  {
    id: "code",
    label: "Darli Code",
    labelFa: "دارلی کد",
    short: "Code",
    shortFa: "کد",
    description: "Claude-Code-style workspace: file tree, diffs, terminal output, plans.",
    descriptionFa: "فضای کدنویسی حرفه‌ای: درخت فایل، دیف، خروجی ترمینال و پلن.",
    accent: "text-emerald-300",
    ring: "border-emerald-400/25 bg-emerald-500/10",
  },
];

export const MODE_IDS = MODES.map((m) => m.id);

export function modeMeta(mode: Mode | undefined): ModeMeta {
  return MODES.find((m) => m.id === mode) ?? MODES[1];
}

export function isSearchMode(mode: Mode | undefined) {
  return mode === "search" || mode === "deep" || mode === "google";
}

export function usesTools(mode: Mode | undefined) {
  return mode !== "chat";
}
