/**
 * Quota view + panel selection, on the client side.
 *
 * The client sees quota through two channels, both already produced by the panel:
 *
 *   1. `Subscription-Userinfo` on the subscription response — `upload/download/total/expiry`,
 *      no extra credential needed (this is what the panel emits when a daily budget is set);
 *   2. `GET /__quota?token=` on the data plane — richer (`exhausted`, `unknown`) but requires the
 *      shared probe token, so it is optional per panel.
 *
 * Selection mirrors the server policy (sticky until drained, then pool order) so the client and
 * the panel never disagree about which account should be serving. Disagreement here is the worst
 * possible failure mode: the client would keep refreshing an exhausted account forever.
 */

export interface PanelConfig {
  /** Operator-facing label (Persian names are fine) */
  name: string
  /** Panel base URL, e.g. https://abc.pages.dev */
  url: string
  /** Subscription token: the UUID path token or a signed `?sub=` value */
  token: string
  /** Optional `/__quota` probe token (same value on both sides) */
  probeToken?: string
  /** Free-form note */
  note?: string
}

export interface PanelUsage {
  name: string
  /** Bytes credited today (upload+download as reported by the panel) */
  usedBytes: number
  /** Daily budget in bytes; 0 = unlimited */
  limitBytes: number
  /** Epoch seconds when the budget resets; 0 = unknown */
  expiry: number
  /** Which account the panel itself considers active */
  activeAccount?: string
  secondsToReset?: number
  /** Probe/markdown failed → usage unknown, must not be treated as idle */
  unknown: boolean
  error?: string
}

export interface ClientState {
  panels: PanelConfig[]
  /** Panel currently in use (sticky). Null = never selected. */
  current: string | null
  /** When `current` was chosen (epoch ms) — drives the re-check interval */
  switchedAt: number
  usage: Record<string, PanelUsage>
  /** Last subscription payload per panel, so `refresh` failures still leave a usable file */
  lastGood?: Record<string, { at: number; bytes: number }>
}

const GIB = 1024 * 1024 * 1024

/** Parse `upload=1; download=2; total=3; expiry=4` (order and spacing vary between clients) */
export function parseUserinfo(header: string | null | undefined): Omit<PanelUsage, 'name' | 'unknown'> {
  const out = { usedBytes: 0, limitBytes: 0, expiry: 0 }
  if (!header) return out
  const num = (key: string): number => {
    const m = header.match(new RegExp(`${key}\\s*=\\s*(\\d+)`))
    const v = m ? Number(m[1]) : Number.NaN
    return Number.isFinite(v) && v >= 0 ? v : 0
  }
  // The panel reports the same day-total in both fields (proxy traffic is symmetric per request,
  // and the panel cannot split it per client) — take the max, never the sum.
  out.usedBytes = Math.max(num('upload'), num('download'))
  out.limitBytes = num('total')
  out.expiry = num('expiry')
  return out
}

export function usageFromProbe(json: unknown, fallbackName: string): PanelUsage {
  if (!json || typeof json !== 'object') {
    return { name: fallbackName, usedBytes: 0, limitBytes: 0, expiry: 0, unknown: true, error: 'bad-payload' }
  }
  const o = json as Record<string, unknown>
  if (typeof o.used !== 'number' || !Number.isFinite(o.used)) {
    return { name: fallbackName, usedBytes: 0, limitBytes: 0, expiry: 0, unknown: true, error: 'bad-used' }
  }
  return {
    name: fallbackName,
    usedBytes: Math.max(0, Math.floor(o.used)),
    limitBytes: typeof o.limit === 'number' && o.limit > 0 ? Math.floor(o.limit) : 0,
    // `/__quota` gives seconds until the UTC reset, not an epoch — do not mix the two up
    expiry: 0,
    secondsToReset: typeof o.reset === 'number' && Number.isFinite(o.reset) && o.reset > 0 ? Math.floor(o.reset) : undefined,
    activeAccount: typeof o.active === 'string' ? o.active : undefined,
    unknown: o.unknown === true,
  }
}

export function remainingRatio(usage: PanelUsage): number {
  if (usage.unknown) return -1
  if (!usage.limitBytes) return Infinity // unlimited ranks best, like the server's dailyGB=0
  return Math.max(0, (usage.limitBytes - usage.usedBytes) / usage.limitBytes)
}

export function isDrained(usage: PanelUsage | undefined): boolean {
  if (!usage || usage.unknown) return false
  if (!usage.limitBytes) return false
  return usage.usedBytes > usage.limitBytes
}

export interface Selection {
  name: string
  reason: 'sticky' | 'rotated' | 'first-available' | 'fallback'
  /** True when every known panel looks drained — keep the current one, tell the user */
  allDrained: boolean
}

/**
 * Sticky-until-drained selection, in configured order.
 *
 * `current` is kept while it is configured and not drained. Otherwise the first non-drained panel
 * wins. If everything is drained we return the current (or first) panel with `allDrained`, because
 * silently switching to another equally-dead panel would hide the real problem from the user.
 */
export function selectPanel(
  state: { panels: PanelConfig[]; current: string | null },
  usage: Record<string, PanelUsage>
): Selection {
  const names = state.panels.map((p) => p.name)
  if (names.length === 0) return { name: '', reason: 'fallback', allDrained: true }
  const current = state.current && names.includes(state.current) ? state.current : null
  if (current && !isDrained(usage[current])) return { name: current, reason: 'sticky', allDrained: false }
  for (const name of names) {
    if (!isDrained(usage[name])) {
      return { name, reason: current ? 'rotated' : 'first-available', allDrained: false }
    }
  }
  return { name: current ?? names[0]!, reason: 'fallback', allDrained: true }
}

/** `watch` cadence: check often when close to the cap, lazily otherwise */
export function nextCheckMs(usage: PanelUsage | undefined): number {
  if (!usage || usage.unknown) return 15 * 60_000
  if (!usage.limitBytes) return 60 * 60_000
  const ratio = usage.usedBytes / usage.limitBytes
  if (ratio >= 1) return 60_000
  if (ratio >= 0.9) return 2 * 60_000
  if (ratio >= 0.75) return 10 * 60_000
  return 30 * 60_000
}

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let value = bytes
  let unit = 0
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024
    unit += 1
  }
  return `${value >= 100 || unit <= 1 ? Math.round(value) : value.toFixed(1)} ${units[unit]}`
}

export function formatGB(bytes: number): string {
  return `${(bytes / GIB).toFixed(2)} GB`
}

export function formatCountdown(seconds: number): string {
  const s = Math.max(0, Math.round(seconds))
  const h = Math.floor(s / 3600)
  const m = Math.floor((s % 3600) / 60)
  return h > 0 ? `${h}h ${m}m` : `${m}m`
}
