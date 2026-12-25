"use client";

import type { ReactNode } from "react";
import { cn } from "@/lib/utils";

export function PageHeader({
  icon,
  title,
  subtitle,
  actions,
  className,
}: {
  icon?: ReactNode;
  title: string;
  subtitle?: string;
  actions?: ReactNode;
  className?: string;
}) {
  return (
    <div className={cn("mb-5 flex flex-wrap items-start justify-between gap-3", className)}>
      <div className="flex items-start gap-3">
        {icon && (
          <div className="mt-0.5 grid size-9 shrink-0 place-items-center rounded-xl border border-white/[0.08] bg-gradient-to-br from-violet-500/20 to-cyan-400/10 text-violet-200">
            {icon}
          </div>
        )}
        <div>
          <h1 className="text-[18px] font-semibold tracking-[-0.02em] text-ink-100">{title}</h1>
          {subtitle && <p className="mt-0.5 max-w-[68ch] text-[12px] leading-relaxed text-ink-400">{subtitle}</p>}
        </div>
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}

export function PageShell({ children, wide = false }: { children: ReactNode; wide?: boolean }) {
  return (
    <div className="scroll h-full overflow-y-auto">
      <div className={cn("mx-auto w-full px-4 py-5 sm:px-6 sm:py-6", wide ? "max-w-[1280px]" : "max-w-[1120px]")}>{children}</div>
    </div>
  );
}
