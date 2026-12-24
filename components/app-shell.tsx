"use client";

import { useEffect, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { Menu, Plus } from "lucide-react";
import { usePrefs, useThreads } from "@/lib/client/store";
import { Sidebar } from "./sidebar";
import { CommandPalette } from "./command-palette";
import { Logo } from "./brand";

export function AppShell({ children }: { children: ReactNode }) {
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const router = useRouter();
  const { providerId, model, agentMode } = usePrefs();
  const create = useThreads((s) => s.create);
  const setActive = useThreads((s) => s.setActive);

  const newChat = () => {
    const state = useThreads.getState();
    const empty = state.threads.find((thread) => thread.messages.length === 0);
    if (empty) {
      state.setActive(empty.id);
      router.push("/");
      return;
    }
    create({ providerId, model, agentMode });
    router.push("/");
  };

  useEffect(() => {
    const handler = (event: KeyboardEvent) => {
      const meta = event.metaKey || event.ctrlKey;
      if (meta && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setPaletteOpen((v) => !v);
      }
      if (meta && event.key.toLowerCase() === "j") {
        event.preventDefault();
        setActive(null);
        create({ providerId, model, agentMode });
        router.push("/");
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [agentMode, create, model, providerId, router, setActive]);

  return (
    <div className="relative flex h-dvh w-full overflow-hidden">
      <div className="aurora" />
      <Sidebar
        mobileOpen={mobileOpen}
        onCloseMobile={() => setMobileOpen(false)}
        onOpenPalette={() => setPaletteOpen(true)}
        onNewChat={newChat}
      />
      <div className="relative z-10 flex min-w-0 flex-1 flex-col">
        <div className="flex items-center gap-2 border-b border-white/[0.06] px-3 py-2 lg:hidden">
          <button onClick={() => setMobileOpen(true)} className="grid size-8 place-items-center rounded-lg text-ink-300 hover:bg-white/5" aria-label="Menu">
            <Menu className="size-4" />
          </button>
          <Logo />
          <button
            onClick={newChat}
            className="ms-auto grid size-8 place-items-center rounded-lg border border-white/10 bg-white/[0.04] text-violet-300"
            aria-label="New chat"
          >
            <Plus className="size-4" />
          </button>
        </div>
        <main className="min-h-0 flex-1 overflow-hidden">{children}</main>
      </div>
      <CommandPalette open={paletteOpen} onClose={() => setPaletteOpen(false)} onNewChat={newChat} />
    </div>
  );
}
