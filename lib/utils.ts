import { clsx, type ClassValue } from "clsx";
import { twMerge } from "tailwind-merge";

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs));
}

export function uid(prefix = "") {
  const id =
    typeof crypto !== "undefined" && "randomUUID" in crypto
      ? crypto.randomUUID().replace(/-/g, "").slice(0, 16)
      : Math.random().toString(36).slice(2) + Date.now().toString(36);
  return prefix ? `${prefix}_${id}` : id;
}

export function now() {
  return Date.now();
}

export function formatBytes(n: number) {
  if (!n) return "0 B";
  const units = ["B", "KB", "MB", "GB"];
  const i = Math.min(units.length - 1, Math.floor(Math.log(n) / Math.log(1024)));
  return `${(n / 1024 ** i).toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
}

export function formatNumber(n: number) {
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(1)}M`;
  if (n >= 1_000) return `${(n / 1_000).toFixed(1)}K`;
  return String(n);
}

export function timeAgo(ts: number, locale = "en") {
  const diff = Date.now() - ts;
  const rtf = new Intl.RelativeTimeFormat(locale, { numeric: "auto" });
  const units: [Intl.RelativeTimeFormatUnit, number][] = [
    ["year", 31536000000],
    ["month", 2592000000],
    ["week", 604800000],
    ["day", 86400000],
    ["hour", 3600000],
    ["minute", 60000],
  ];
  for (const [unit, ms] of units) {
    if (diff >= ms) return rtf.format(-Math.floor(diff / ms), unit);
  }
  return rtf.format(0, "second");
}

export function formatClock(ts: number, locale = "en") {
  return new Date(ts).toLocaleString(locale === "fa" ? "fa-IR" : "en-GB", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function isPersian(text: string) {
  const fa = (text.match(/[\u0600-\u06FF]/g) || []).length;
  return fa > Math.max(4, text.length * 0.08);
}

export function truncate(text: string, max: number) {
  if (text.length <= max) return text;
  return `${text.slice(0, max - 1)}…`;
}

export function safeJson<T>(text: string, fallback: T): T {
  try {
    return JSON.parse(text) as T;
  } catch {
    return fallback;
  }
}

export function titleFrom(text: string) {
  const clean = text.replace(/\s+/g, " ").trim();
  if (!clean) return "New chat";
  return truncate(clean, 58);
}

export function extOf(name: string) {
  const m = name.toLowerCase().match(/\.([a-z0-9]+)$/);
  return m?.[1] ?? "";
}

export const IMAGE_EXT = ["png", "jpg", "jpeg", "webp", "gif", "avif"];
export const TEXT_EXT = [
  "txt", "md", "mdx", "json", "jsonc", "yaml", "yml", "toml", "csv", "tsv", "xml",
  "html", "htm", "css", "scss", "js", "jsx", "ts", "tsx", "py", "rb", "go", "rs",
  "java", "kt", "c", "h", "cpp", "cs", "php", "swift", "sh", "bash", "sql", "env",
  "gitignore", "dockerfile", "svg", "log", "ini",
];

export function langFromPath(path: string) {
  const ext = extOf(path);
  const map: Record<string, string> = {
    ts: "typescript", tsx: "tsx", js: "javascript", jsx: "jsx", py: "python",
    rb: "ruby", rs: "rust", go: "go", java: "java", kt: "kotlin", c: "c",
    h: "c", cpp: "cpp", cs: "csharp", php: "php", swift: "swift", sh: "bash",
    css: "css", scss: "scss", html: "html", htm: "html", json: "json",
    yaml: "yaml", yml: "yaml", toml: "toml", md: "markdown", mdx: "markdown",
    sql: "sql", svg: "xml", xml: "xml", csv: "csv",
  };
  return map[ext] ?? ext;
}

export function downloadBlob(filename: string, data: BlobPart, type = "text/plain") {
  const blob = new Blob([data], { type });
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 2000);
}

export function copyText(text: string) {
  if (navigator.clipboard?.writeText) return navigator.clipboard.writeText(text);
  const ta = document.createElement("textarea");
  ta.value = text;
  document.body.appendChild(ta);
  ta.select();
  document.execCommand("copy");
  ta.remove();
  return Promise.resolve();
}

export function cxNumber(n: number) {
  return new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1 }).format(n);
}
