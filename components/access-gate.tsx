"use client";

import { useEffect, useState, type ReactNode } from "react";
import { ArrowRight, KeyRound, Loader2, Lock } from "lucide-react";
import { api } from "@/lib/client/api";
import { Logo } from "./brand";

export function AccessGate({ children }: { children: ReactNode }) {
  const [state, setState] = useState<"checking" | "locked" | "open">("checking");
  const [code, setCode] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    api<{ required: boolean; ok: boolean }>("/api/auth")
      .then((data) => setState(data.required && !data.ok ? "locked" : "open"))
      .catch(() => setState("open"));
  }, []);

  const submit = async () => {
    if (!code.trim()) return;
    setBusy(true);
    setError("");
    try {
      localStorage.setItem("gd.access", code.trim());
      const data = await api<{ ok: boolean; error?: string }>("/api/auth", {
        method: "POST",
        body: JSON.stringify({ code: code.trim() }),
      });
      if (data.ok) setState("open");
      else {
        localStorage.removeItem("gd.access");
        setError(data.error || "Invalid access code");
      }
    } catch (err) {
      localStorage.removeItem("gd.access");
      setError((err as Error).message);
    } finally {
      setBusy(false);
    }
  };

  if (state === "open") return <>{children}</>;
  if (state === "checking") {
    return (
      <div className="grid h-dvh place-items-center bg-ink-950">
        <Loader2 className="size-5 animate-spin text-violet-400/60" />
      </div>
    );
  }

  return (
    <div className="relative grid h-dvh place-items-center overflow-hidden bg-ink-950 px-4">
      <div className="aurora" />
      <div className="relative z-10 w-full max-w-sm">
        <div className="mb-6 flex justify-center"><Logo /></div>
        <div className="rounded-2xl border border-white/10 bg-[#0c0c14]/90 p-5 shadow-2xl backdrop-blur-xl">
          <div className="mb-1 flex items-center gap-2 text-[13px] font-medium text-ink-100">
            <Lock className="size-4 text-violet-300" /> Private workspace
          </div>
          <p className="mb-4 text-[11px] leading-relaxed text-ink-400">
            This GrokDesk deployment is protected. Enter the access code configured by the owner.
          </p>
          <label className="mb-1 block text-[10px] uppercase tracking-wide text-ink-400">Access code</label>
          <div className="relative">
            <KeyRound className="pointer-events-none absolute start-2.5 top-1/2 size-3.5 -translate-y-1/2 text-ink-400" />
            <input
              autoFocus
              type="password"
              value={code}
              onChange={(e) => setCode(e.target.value)}
              onKeyDown={(e) => e.key === "Enter" && void submit()}
              className="input ps-8"
              placeholder="••••••••"
            />
          </div>
          {error && <p className="mt-2 text-[10.5px] text-rose-300">{error}</p>}
          <button onClick={() => void submit()} disabled={busy || !code.trim()} className="btn btn-primary mt-3 w-full justify-center">
            {busy ? <Loader2 className="size-4 animate-spin" /> : <ArrowRight className="size-4" />}
            Unlock
          </button>
        </div>
        <p className="mt-3 text-center text-[9.5px] text-ink-400/60">Set ACCESS_CODE in your environment to change this gate.</p>
      </div>
    </div>
  );
}
