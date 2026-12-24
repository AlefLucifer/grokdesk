"use client";

import { Braces, Plug, Send, Shapes, Triangle, Zap } from "lucide-react";
import type { ConnectorType } from "@/lib/types";
import { cn } from "@/lib/utils";

export function GitHubIcon({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden="true">
      <path d="M12 .5C5.73.5.75 5.48.75 11.75c0 4.99 3.23 9.22 7.72 10.72.56.1.77-.24.77-.54v-1.9c-3.14.68-3.8-1.34-3.8-1.34-.51-1.3-1.25-1.65-1.25-1.65-1.02-.7.08-.69.08-.69 1.13.08 1.72 1.16 1.72 1.16 1 1.72 2.63 1.22 3.27.93.1-.72.4-1.22.72-1.5-2.51-.29-5.15-1.25-5.15-5.58 0-1.23.44-2.24 1.16-3.03-.12-.29-.5-1.44.11-3 0 0 .94-.3 3.09 1.16.9-.25 1.86-.38 2.82-.38s1.92.13 2.82.38c2.14-1.46 3.08-1.16 3.08-1.16.62 1.56.23 2.71.12 3 .72.79 1.15 1.8 1.15 3.03 0 4.34-2.64 5.29-5.16 5.57.41.35.77 1.05.77 2.12v3.14c0 .3.2.65.78.54 4.48-1.5 7.71-5.73 7.71-10.72C23.25 5.48 18.27.5 12 .5Z" />
    </svg>
  );
}

export function Logo({ className, mark = false }: { className?: string; mark?: boolean }) {
  return (
    <div className={cn("flex items-center gap-2.5", className)}>
      <div className="relative grid size-8 shrink-0 place-items-center overflow-hidden rounded-[10px] bg-gradient-to-br from-violet-500 via-fuchsia-500 to-cyan-400 p-[1.5px] shadow-[0_0_24px_-8px_rgba(139,92,246,.9)]">
        <div className="grid size-full place-items-center rounded-[8.5px] bg-[#0a0a11]">
          <svg viewBox="0 0 24 24" className="size-[18px]" aria-hidden="true">
            <defs>
              <linearGradient id="lg" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" stopColor="#c4b5fd" />
                <stop offset=".5" stopColor="#a5f3fc" />
                <stop offset="1" stopColor="#f9a8d4" />
              </linearGradient>
            </defs>
            <path
              d="M6.1 2.6h5.9c5.2 0 8.9 3.8 8.9 9.4s-3.7 9.4-8.9 9.4H6.1a1.4 1.4 0 0 1-1.4-1.4V4a1.4 1.4 0 0 1 1.4-1.4Zm3.5 3.7v11.4h2.2c3 0 4.8-2.2 4.8-5.7s-1.8-5.7-4.8-5.7H9.6Z"
              fill="url(#lg)"
            />
            <path d="M16.9 6.4l2.9 2.9-2.9 2.9" fill="none" stroke="#a5f3fc" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" opacity=".85" />
          </svg>
        </div>
      </div>
      {!mark && (
        <div className="flex min-w-0 flex-col leading-none">
          <span className="text-[13.5px] font-semibold tracking-[0.12em] text-ink-100">DARLI <span className="text-violet-300">AI</span></span>
          <span className="mt-1 text-[8.5px] tracking-[0.2em] text-ink-400">ONE MIND. EVERY MODEL.</span>
        </div>
      )}
    </div>
  );
}

export function ConnectorIcon({ type, className }: { type: ConnectorType; className?: string }) {
  const cls = cn("size-[18px]", className);
  switch (type) {
    case "github":
      return <GitHubIcon className={cls} />;
    case "vercel":
      return <Triangle className={cn(cls, "fill-current")} />;
    case "supabase":
      return <Zap className={cls} />;
    case "telegram":
      return <Send className={cls} />;
    case "instagram":
      return <Shapes className={cls} />;
    case "notion":
      return <Braces className={cls} />;
    case "linear":
      return <FigJamIcon className={cls} />;
    case "figma":
      return <FigmaIcon className={cls} />;
    case "mcp":
      return <Plug className={cls} />;
    default:
      return <Plug className={cls} />;
  }
}

function FigmaIcon({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" className={className} aria-hidden="true">
      <path d="M9 2.5h3v6.5H9a3.25 3.25 0 0 1 0-6.5Z" />
      <path d="M12 2.5h3a3.25 3.25 0 0 1 0 6.5h-3V2.5Z" />
      <path d="M12 9h3a3.25 3.25 0 1 1-3 3.25V9Z" />
      <path d="M9 9h3v6.5H9a3.25 3.25 0 0 1 0-6.5Z" />
      <path d="M9 15.5h3v3.25A3.25 3.25 0 1 1 9 15.5Z" />
    </svg>
  );
}

function FigJamIcon({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" className={className} aria-hidden="true">
      <path d="M4 6h16M4 12h10M4 18h16" strokeLinecap="round" />
    </svg>
  );
}
