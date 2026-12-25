"use client";

import { create } from "zustand";
import { persist } from "zustand/middleware";
import type { ChatMessage, Mode, Thread } from "@/lib/types";
import { titleFrom, uid } from "@/lib/utils";

interface PrefsState {
  providerId: string;
  model: string;
  agentMode: boolean;
  mode: Mode;
  temperature: number;
  maxTokens: number;
  /** 0 = automatic (8k chat / 12k agent / 24k code). */
  contextBudget: number;
  /** 0 = automatic (12k chat / 40k agent / 60k code). */
  turnTokenBudget: number;
  toolPolicy: "auto" | "always" | "off";
  dailyTokenBudget: number;
  autoSpeak: boolean;
  compact: boolean;
  sidebarCollapsed: boolean;
  artifactOpen: boolean;
  customSystem: string;
  set: (patch: Partial<Omit<PrefsState, "set">>) => void;
}

export const usePrefs = create<PrefsState>()(
  persist(
    (set) => ({
      providerId: "demo",
      model: "demo-engine",
      agentMode: true,
      mode: "agent",
      temperature: 0.7,
      maxTokens: 4096,
      contextBudget: 0,
      turnTokenBudget: 0,
      toolPolicy: "auto",
      dailyTokenBudget: 1000000,
      autoSpeak: false,
      compact: true,
      sidebarCollapsed: false,
      artifactOpen: false,
      customSystem: "",
      set: (patch) => set(patch as Partial<PrefsState>),
    }),
    { name: "gd.prefs", skipHydration: true }
  )
);

interface ThreadsState {
  threads: Thread[];
  activeId: string | null;
  create: (init?: Partial<Thread>) => Thread;
  update: (id: string, patch: Partial<Thread>) => void;
  remove: (id: string) => void;
  duplicate: (id: string) => Thread | null;
  togglePin: (id: string) => void;
  setActive: (id: string | null) => void;
  addMessage: (id: string, message: ChatMessage) => void;
  updateMessage: (threadId: string, messageId: string, patch: Partial<ChatMessage>) => void;
  truncateAfter: (threadId: string, messageId: string) => void;
  clearAll: () => void;
  importThreads: (threads: Thread[]) => void;
}

export const useThreads = create<ThreadsState>()(
  persist(
    (set, get) => ({
      threads: [],
      activeId: null,
      create: (init = {}) => {
        const thread: Thread = {
          id: uid("t"),
          title: "New chat",
          createdAt: Date.now(),
          updatedAt: Date.now(),
          messages: [],
          providerId: init.providerId || "demo",
          model: init.model || "demo-engine",
          agentMode: init.agentMode ?? true,
          mode: init.mode ?? "agent",
          ...init,
        };
        set((s) => ({ threads: [thread, ...s.threads].slice(0, 120), activeId: thread.id }));
        return thread;
      },
      update: (id, patch) =>
        set((s) => ({
          threads: s.threads.map((t) => (t.id === id ? { ...t, ...patch, updatedAt: Date.now() } : t)),
        })),
      remove: (id) =>
        set((s) => {
          const threads = s.threads.filter((t) => t.id !== id);
          return { threads, activeId: s.activeId === id ? threads[0]?.id ?? null : s.activeId };
        }),
      duplicate: (id) => {
        const src = get().threads.find((t) => t.id === id);
        if (!src) return null;
        const copy: Thread = {
          ...src,
          id: uid("t"),
          title: `${src.title} (copy)`,
          createdAt: Date.now(),
          updatedAt: Date.now(),
          pinned: false,
          messages: src.messages.map((m) => ({ ...m, id: uid("m") })),
        };
        set((s) => ({ threads: [copy, ...s.threads], activeId: copy.id }));
        return copy;
      },
      togglePin: (id) =>
        set((s) => ({
          threads: s.threads.map((t) => (t.id === id ? { ...t, pinned: !t.pinned } : t)),
        })),
      setActive: (id) => set({ activeId: id }),
      addMessage: (id, message) =>
        set((s) => ({
          threads: s.threads.map((t) => {
            if (t.id !== id) return t;
            const isFirstUser = t.messages.length === 0 && message.role === "user";
            return {
              ...t,
              title: isFirstUser ? titleFrom(message.content) : t.title,
              messages: [...t.messages, message],
              updatedAt: Date.now(),
            };
          }),
        })),
      updateMessage: (threadId, messageId, patch) =>
        set((s) => ({
          threads: s.threads.map((t) =>
            t.id === threadId
              ? { ...t, messages: t.messages.map((m) => (m.id === messageId ? { ...m, ...patch } : m)) }
              : t
          ),
        })),
      truncateAfter: (threadId, messageId) =>
        set((s) => ({
          threads: s.threads.map((t) => {
            if (t.id !== threadId) return t;
            const idx = t.messages.findIndex((m) => m.id === messageId);
            return idx < 0 ? t : { ...t, messages: t.messages.slice(0, idx) };
          }),
        })),
      clearAll: () => set({ threads: [], activeId: null }),
      importThreads: (threads) =>
        set((s) => {
          const existing = new Set(s.threads.map((t) => t.id));
          const merged = [...threads.filter((t) => t?.id && !existing.has(t.id)), ...s.threads];
          return { threads: merged.slice(0, 120) };
        }),
    }),
    { name: "gd.threads", skipHydration: true }
  )
);

export function activeThread() {
  const { threads, activeId } = useThreads.getState();
  return threads.find((t) => t.id === activeId) ?? null;
}
