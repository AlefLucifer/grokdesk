"use client";

import { accessHeader, sessionId } from "./api";

const IMAGE_EXT = /\.(png|jpe?g|webp|gif|svg)$/i;

export function isImagePath(path: string) {
  return IMAGE_EXT.test(path);
}

/**
 * Workspace media is behind the same session/access headers as the API, so a
 * plain <img src="/api/workspace?..."> cannot load it. Fetch a blob URL and
 * revoke it when the component is done.
 */
export async function workspaceObjectUrl(path: string, signal?: AbortSignal): Promise<string> {
  const res = await fetch(`/api/workspace?path=${encodeURIComponent(path)}&raw=1`, {
    headers: { "x-gd-session": sessionId(), ...accessHeader() },
    cache: "no-store",
    signal,
  });
  if (!res.ok) throw new Error(`Could not load ${path} (${res.status})`);
  const blob = await res.blob();
  return URL.createObjectURL(blob);
}
