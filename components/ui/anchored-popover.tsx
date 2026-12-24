"use client";

import { useCallback, useEffect, useLayoutEffect, useRef, useState, type CSSProperties, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { cn } from "@/lib/utils";

/**
 * A portal popover that is always fully visible.
 *
 * Menus used to be absolutely positioned inside scroll containers (the chat
 * header, the studio header). On short screens and on mobile they opened above
 * the trigger and were clipped off-screen. This component measures the trigger,
 * flips above/below, clamps horizontally and caps the height to the free space.
 */
export function AnchoredPopover({
  open,
  anchorRef,
  onClose,
  children,
  align = "start",
  width = 368,
  maxHeight = 460,
  className,
  offset = 8,
}: {
  open: boolean;
  anchorRef: React.RefObject<HTMLElement | null>;
  onClose: () => void;
  children: ReactNode;
  align?: "start" | "end";
  width?: number;
  maxHeight?: number;
  className?: string;
  offset?: number;
}) {
  const [mounted, setMounted] = useState(false);
  const [style, setStyle] = useState<CSSProperties>({ opacity: 0 });
  const panelRef = useRef<HTMLDivElement>(null);

  useEffect(() => setMounted(true), []);

  const place = useCallback(() => {
    const anchor = anchorRef.current;
    if (!anchor) return;
    const rect = anchor.getBoundingClientRect();
    const vv = window.visualViewport;
    const vw = vv?.width ?? document.documentElement.clientWidth;
    const vh = vv?.height ?? window.innerHeight;
    const vTop = vv?.offsetTop ?? 0;
    const vLeft = vv?.offsetLeft ?? 0;
    const w = Math.min(width, vw - 16);
    let left = align === "end" ? rect.right - w : rect.left;
    left = Math.max(vLeft + 8, Math.min(left, vLeft + vw - w - 8));
    const below = vTop + vh - rect.bottom - offset - 8;
    const above = rect.top - offset - (vTop + 8);
    const openUp = below < Math.min(maxHeight, 240) && above > below;
    const h = Math.max(180, Math.min(maxHeight, openUp ? above : below));
    const top = openUp ? Math.max(vTop + 8, rect.top - offset - h) : rect.bottom + offset;
    setStyle({ left, top, width: w, maxHeight: h });
  }, [align, anchorRef, maxHeight, offset, width]);

  useLayoutEffect(() => {
    if (!open) return;
    place();
    const id = requestAnimationFrame(place);
    return () => cancelAnimationFrame(id);
  }, [open, place]);

  useEffect(() => {
    if (!open) return;
    const onPointer = (event: PointerEvent) => {
      const target = event.target as Node;
      if (anchorRef.current?.contains(target) || panelRef.current?.contains(target)) return;
      onClose();
    };
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    const onScroll = () => place();
    document.addEventListener("pointerdown", onPointer, true);
    document.addEventListener("keydown", onKey);
    window.addEventListener("resize", onScroll);
    window.addEventListener("scroll", onScroll, true);
    return () => {
      document.removeEventListener("pointerdown", onPointer, true);
      document.removeEventListener("keydown", onKey);
      window.removeEventListener("resize", onScroll);
      window.removeEventListener("scroll", onScroll, true);
    };
  }, [open, onClose, place, anchorRef]);

  if (!mounted || !open) return null;

  return createPortal(
    <div
      ref={panelRef}
      role="dialog"
      style={style}
      className={cn(
        "fixed z-[90] flex flex-col overflow-hidden rounded-xl border border-white/10 bg-[#0b0b13]/[0.985] shadow-[0_30px_100px_-18px_rgba(0,0,0,.95)] backdrop-blur-2xl fade-up",
        className
      )}
    >
      {children}
    </div>,
    document.body
  );
}
