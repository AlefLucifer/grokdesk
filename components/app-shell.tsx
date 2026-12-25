"use client";

import { useEffect, useState, type ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import { Clapperboard, Code2, Home, Menu, MoreHorizontal, Plus, Smartphone } from "lucide-react";
import { usePrefs, useThreads } from "@/lib/client/store";
import { Sidebar } from "./sidebar";
import { CommandPalette } from "./command-palette";
import { Logo } from "./brand";
import { cn } from "@/lib/utils";

export function AppShell({ children }: { children: ReactNode }) {
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);
  const router = useRouter();
  const pathname = usePathname();
  const { providerId, model, agentMode, mode } = usePrefs();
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
    create({ providerId, model, agentMode, mode });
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
        create({ providerId, model, agentMode, mode });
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
        <main className="min-h-0 flex-1 overflow-hidden pb-[calc(56px+env(safe-area-inset-bottom))] lg:pb-0">{children}</main>
      </div>

      {/* Mobile app bar — keeps the five primary destinations one thumb away. */}
      <nav className="fixed inset-x-0 bottom-0 z-40 flex h-[calc(56px+env(safe-area-inset-bottom))] items-start gap-0.5 border-t border-white/[0.07] bg-[#07070c]/95 px-1.5 pt-1 backdrop-blur-xl lg:hidden">
        {([
          { href: "/", label: "Chat", icon: Home },
          { href: "/code", label: "Code", icon: Code2 },
          { href: "/studio", label: "Studio", icon: Clapperboard },
          { href: "/build", label: "Build", icon: Smartphone },
        ] as const).map((item) => {
          const active = pathname === item.href;
          const Icon = item.icon;
          return (
            <button
              key={item.href}
              onClick={() => router.push(item.href)}
              className={cn(
                "flex flex-1 flex-col items-center gap-0.5 rounded-lg py-1.5 text-[9.5px] transition-colors",
                active ? "text-violet-200" : "text-ink-400"
              )}
            >
              <span className={cn("grid size-7 place-items-center rounded-lg", active && "bg-violet-500/15")}>
                <Icon className="size-4" />
              </span>
              {item.label}
            </button>
          );
        })}
        <button
          onClick={() => setMobileOpen(true)}
          className="flex flex-1 flex-col items-center gap-0.5 rounded-lg py-1.5 text-[9.5px] text-ink-400"
        >
          <span className="grid size-7 place-items-center rounded-lg">
            <MoreHorizontal className="size-4" />
          </span>
          More
        </button>
      </nav>

      <CommandPalette open={paletteOpen} onClose={() => setPaletteOpen(false)} onNewChat={newChat} />
    </div>
  );
}
