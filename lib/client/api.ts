"use client";

const SID_KEY = "gd.sid";

export function sessionId(): string {
  if (typeof window === "undefined") return "server";
  let id = localStorage.getItem(SID_KEY);
  if (!id || !/^[a-zA-Z0-9_-]{6,80}$/.test(id)) {
    id = `u_${crypto.randomUUID().replace(/-/g, "").slice(0, 24)}`;
    localStorage.setItem(SID_KEY, id);
  }
  return id;
}

export function accessHeader(): Record<string, string> {
  if (typeof window === "undefined") return {};
  const code = localStorage.getItem("gd.access");
  return code ? { "x-gd-access": code } : {};
}

export async function api<T = unknown>(path: string, init: RequestInit = {}): Promise<T> {
  const res = await fetch(path, {
    ...init,
    headers: {
      "x-gd-session": sessionId(),
      ...accessHeader(),
      ...(init.body && !(init.body instanceof FormData) ? { "Content-Type": "application/json" } : {}),
      ...(init.headers || {}),
    },
    cache: "no-store",
  });
  const text = await res.text();
  let data: unknown = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  if (!res.ok) {
    const message =
      (data as { error?: string })?.error ||
      (typeof data === "string" ? data.slice(0, 300) : "") ||
      `Request failed (${res.status})`;
    throw new Error(message);
  }
  return data as T;
}

export interface StreamHandlers {
  onEvent: (event: import("@/lib/types").StreamEvent) => void;
  signal?: AbortSignal;
}

export async function streamChat(body: unknown, handlers: StreamHandlers) {
  const res = await fetch("/api/chat", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-gd-session": sessionId(),
      ...accessHeader(),
    },
    body: JSON.stringify(body),
    signal: handlers.signal,
  });

  if (!res.ok) {
    let message = `Request failed (${res.status})`;
    try {
      const data = await res.json();
      message = data.error || message;
    } catch {
      /* ignore */
    }
    throw new Error(message);
  }
  if (!res.body) throw new Error("No stream returned");

  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  while (true) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });
    const lines = buffer.split("\n");
    buffer = lines.pop() ?? "";
    for (const line of lines) {
      const trimmed = line.trim();
      if (!trimmed) continue;
      try {
        handlers.onEvent(JSON.parse(trimmed));
      } catch {
        /* skip malformed line */
      }
    }
  }
  if (buffer.trim()) {
    try {
      handlers.onEvent(JSON.parse(buffer.trim()));
    } catch {
      /* ignore */
    }
  }
}
