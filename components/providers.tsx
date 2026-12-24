"use client";

import { useEffect, useState, type ReactNode } from "react";
import { I18nProvider } from "@/lib/i18n";
import { usePrefs, useThreads } from "@/lib/client/store";
import { ToastProvider } from "./toast";
import { AccessGate } from "./access-gate";

export function Providers({ children }: { children: ReactNode }) {
  const [ready, setReady] = useState(false);

  useEffect(() => {
    Promise.all([usePrefs.persist.rehydrate(), useThreads.persist.rehydrate()]).finally(() => setReady(true));
  }, []);

  return (
    <I18nProvider>
      <ToastProvider>
        {ready ? (
          <AccessGate>{children}</AccessGate>
        ) : (
          <div className="grid h-dvh place-items-center bg-ink-950">
            <div className="flex flex-col items-center gap-4">
              <div className="grid size-12 place-items-center rounded-2xl bg-gradient-to-br from-violet-500 via-fuchsia-500 to-cyan-400 p-[1.5px]">
                <div className="grid size-full place-items-center rounded-[14px] bg-ink-950">
                  <span className="text-lg font-bold gradient-text">G</span>
                </div>
              </div>
              <div className="h-1 w-24 overflow-hidden rounded-full bg-white/5">
                <div className="h-full w-1/2 shimmer rounded-full bg-violet-400/60" />
              </div>
            </div>
          </div>
        )}
      </ToastProvider>
    </I18nProvider>
  );
}
