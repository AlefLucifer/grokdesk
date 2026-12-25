import "server-only";
import dns from "node:dns/promises";
import net from "node:net";

export class ConnectorError extends Error {
  status: number;
  body?: string;
  constructor(message: string, status = 500, body = "") {
    super(message);
    this.status = status;
    this.body = body;
  }
}

export interface HttpOpts {
  method?: string;
  headers?: Record<string, string>;
  body?: unknown;
  timeout?: number;
  baseUrl?: string;
  query?: Record<string, string | number | undefined>;
}

export async function httpJson<T = unknown>(url: string, opts: HttpOpts = {}): Promise<T> {
  const target = new URL(url.startsWith("http") ? url : `${opts.baseUrl?.replace(/\/$/, "")}${url.startsWith("/") ? "" : "/"}${url}`);
  if (opts.query) {
    for (const [k, v] of Object.entries(opts.query)) {
      if (v !== undefined && v !== null && v !== "") target.searchParams.set(k, String(v));
    }
  }
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), opts.timeout ?? 30000);
  try {
    const res = await fetch(target, {
      method: opts.method || (opts.body ? "POST" : "GET"),
      headers: {
        Accept: "application/json",
        ...(opts.body !== undefined ? { "Content-Type": "application/json" } : {}),
        ...opts.headers,
      },
      body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined,
      signal: controller.signal,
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
      const msg =
        (data as { message?: string; error?: string | { message?: string }; errors?: { message?: string }[] })?.message ||
        (typeof (data as { error?: unknown })?.error === "string" ? (data as { error: string }).error : "") ||
        (data as { errors?: { message?: string }[] })?.errors?.[0]?.message ||
        (typeof data === "string" ? data.slice(0, 300) : "") ||
        `HTTP ${res.status}`;
      throw new ConnectorError(msg, res.status, text.slice(0, 800));
    }
    return data as T;
  } catch (err) {
    if (err instanceof ConnectorError) throw err;
    if ((err as Error).name === "AbortError") throw new ConnectorError("Request timed out", 504);
    throw new ConnectorError((err as Error).message, 502);
  } finally {
    clearTimeout(timer);
  }
}

export function stripTrailing(url: string) {
  return url.replace(/\/+$/, "");
}

/* ── SSRF guard for user-supplied MCP / web endpoints ── */

const PRIVATE_V4 = new net.BlockList();
PRIVATE_V4.addSubnet("10.0.0.0", 8, "ipv4");
PRIVATE_V4.addSubnet("127.0.0.0", 8, "ipv4");
PRIVATE_V4.addSubnet("169.254.0.0", 16, "ipv4");
PRIVATE_V4.addSubnet("172.16.0.0", 12, "ipv4");
PRIVATE_V4.addSubnet("192.168.0.0", 16, "ipv4");
PRIVATE_V4.addAddress("0.0.0.0", "ipv4");

export async function assertPublicUrl(raw: string, allowLocal = false) {
  let url: URL;
  try {
    url = new URL(raw);
  } catch {
    throw new ConnectorError("Invalid URL", 400);
  }
  if (!["http:", "https:"].includes(url.protocol)) throw new ConnectorError("Only http(s) URLs are allowed", 400);
  const host = url.hostname.toLowerCase();
  if (host === "localhost" || host.endsWith(".local") || host.endsWith(".internal")) {
    if (!allowLocal) throw new ConnectorError("Private hosts are blocked", 400);
    return url;
  }
  if (net.isIP(host)) {
    if (!allowLocal && (PRIVATE_V4.check(host, "ipv4") || host.startsWith("::1") || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe80"))) {
      throw new ConnectorError("Private IPs are blocked", 400);
    }
    return url;
  }
  try {
    const records = await dns.lookup(host, { all: true, verbatim: true });
    for (const r of records) {
      if (!allowLocal && (PRIVATE_V4.check(r.address, r.family === 6 ? "ipv6" : "ipv4") || r.address.startsWith("::1") || r.address.startsWith("fc") || r.address.startsWith("fd") || r.address.startsWith("fe80"))) {
        throw new ConnectorError("Host resolves to a private address", 400);
      }
    }
  } catch (err) {
    if (err instanceof ConnectorError) throw err;
    // DNS failure → let fetch surface the real error
  }
  return url;
}

export function truncateJson(value: unknown, max = 12000): string {
  const text = typeof value === "string" ? value : JSON.stringify(value, null, 2);
  if (!text) return "";
  return text.length > max ? `${text.slice(0, max)}\n…[${text.length - max} chars truncated]` : text;
}
