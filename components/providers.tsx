"use client";

import { useEffect, type ReactNode } from "react";
import { I18nProvider } from "@/lib/i18n";
import { usePrefs, useThreads } from "@/lib/client/store";
import { ToastProvider } from "./toast";
import { AccessGate } from "./access-gate";

export function Providers({ children }: { children: ReactNode }) {
  // Persisted prefs rehydrate after mount; pages render their server HTML
  // immediately instead of waiting behind a full-screen splash.
  useEffect(() => {
    void usePrefs.persist.rehydrate();
    void useThreads.persist.rehydrate();
  }, []);

  return (
    <I18nProvider>
      <ToastProvider>
        <AccessGate>{children}</AccessGate>
      </ToastProvider>
    </I18nProvider>
  );
}
