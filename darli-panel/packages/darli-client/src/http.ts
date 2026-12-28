/**
 * HTTP for the client, with the two things the failover logic needs:
 *
 *   - **redirect visibility** — the panel answers an exhausted account with `302` to the peer
 *     subscription. Following it silently would hide the rotation, so the first hop is captured;
 *   - **header capture** — `Subscription-Userinfo` / `Darli-*` are the quota signal.
 *
 * `fetch` is injectable so tests and `--dry-run` never touch the network.
 */
import type { PanelConfig } from './quota.js'
import { parseUserinfo, usageFromProbe, type PanelUsage } from './quota.js'

export type FetchLike = (input: string, init?: RequestInit) => Promise<Response>

export const CLIENT_UA = 'DarliClient/1.0 (+https://github.com/AlefLucifer/darli-panel)'

export interface SubFetchResult {
  body: string
  /** Where the panel redirected on the first hop (failover signal), if any */
  redirectedTo: string | null
  userinfo: Omit<PanelUsage, 'name' | 'unknown'> | null
  activeAccount: string | null
  secondsToReset: number | null
  status: number
}

export function subscriptionUrl(panel: PanelConfig, target?: string): string {
  // The token is either a bare path token (the deployment UUID, or a signed `/sub/<x>` value) or,
  // for users who pasted a whole link from the panel, an absolute URL — both end up the same way.
  const url = isAbsolute(panel.token)
    ? panel.token
    : `${panel.url.replace(/\/+$/, '')}/sub/${panel.token}`
  if (!target) return url
  return `${url}${url.includes('?') ? '&' : '?'}target=${encodeURIComponent(target)}`
}

function isAbsolute(value: string): boolean {
  return /^https?:\/\//i.test(value)
}

export async function fetchSubscription(
  panel: PanelConfig,
  opts: { target?: string; fetchImpl?: FetchLike; timeoutMs?: number } = {}
): Promise<SubFetchResult> {
  const doFetch = opts.fetchImpl ?? fetch
  const url = subscriptionUrl(panel, opts.target)
  const ctrl = new AbortController()
  const timer = opts.timeoutMs ? setTimeout(() => ctrl.abort(), opts.timeoutMs) : null
  try {
    // manual: we want to see the 302 that means "this account is out of budget"
    const first = await doFetch(url, {
      redirect: 'manual',
      signal: ctrl.signal,
      headers: { 'user-agent': CLIENT_UA, accept: '*/*' },
    })
    let redirectedTo: string | null = null
    let res = first
    if (first.status >= 300 && first.status < 400) {
      const location = first.headers.get('location')
      redirectedTo = location
      if (location) res = await doFetch(new URL(location, url).toString(), {
        redirect: 'follow',
        signal: ctrl.signal,
        headers: { 'user-agent': CLIENT_UA, accept: '*/*' },
      })
    }
    if (!res.ok) throw new Error(`subscription HTTP ${res.status}`)
    const userinfo = parseUserinfo(res.headers.get('subscription-userinfo'))
    const reset = res.headers.get('darli-reset-in')
    const body = await res.text()
    if (!body.trim()) throw new Error('subscription body is empty')
    return {
      body,
      redirectedTo,
      userinfo: res.headers.get('subscription-userinfo') ? userinfo : null,
      activeAccount: res.headers.get('darli-active-account'),
      secondsToReset: reset && Number.isFinite(Number(reset)) ? Number(reset) : null,
      status: res.status,
    }
  } finally {
    if (timer) clearTimeout(timer)
  }
}

export async function fetchQuota(
  panel: PanelConfig,
  opts: { fetchImpl?: FetchLike; timeoutMs?: number } = {}
): Promise<PanelUsage> {
  const doFetch = opts.fetchImpl ?? fetch
  if (!panel.probeToken) {
    return { name: panel.name, usedBytes: 0, limitBytes: 0, expiry: 0, unknown: true, error: 'no-probe-token' }
  }
  const ctrl = new AbortController()
  const timer = opts.timeoutMs ? setTimeout(() => ctrl.abort(), opts.timeoutMs) : null
  try {
    const url = `${panel.url.replace(/\/+$/, '')}/__quota?token=${encodeURIComponent(panel.probeToken)}`
    const res = await doFetch(url, { headers: { 'user-agent': CLIENT_UA, accept: 'application/json' }, signal: ctrl.signal })
    if (!res.ok) {
      return { name: panel.name, usedBytes: 0, limitBytes: 0, expiry: 0, unknown: true, error: `HTTP ${res.status}` }
    }
    return usageFromProbe(await res.json(), panel.name)
  } catch (err) {
    return {
      name: panel.name,
      usedBytes: 0,
      limitBytes: 0,
      expiry: 0,
      unknown: true,
      error: err instanceof Error ? err.message : String(err),
    }
  } finally {
    if (timer) clearTimeout(timer)
  }
}

/** Merge the two quota channels: probe wins (authoritative), headers fill the gaps */
export function mergeUsage(probe: PanelUsage | null, sub: SubFetchResult | null, name: string): PanelUsage {
  if (probe && !probe.unknown) {
    return {
      ...probe,
      name,
      activeAccount: sub?.activeAccount ?? probe.activeAccount,
      secondsToReset: sub?.secondsToReset ?? probe.secondsToReset,
    }
  }
  if (sub?.userinfo) {
    return {
      name,
      usedBytes: sub.userinfo.usedBytes,
      limitBytes: sub.userinfo.limitBytes,
      expiry: sub.userinfo.expiry,
      activeAccount: sub.activeAccount ?? undefined,
      secondsToReset: sub.secondsToReset ?? undefined,
      unknown: false,
      error: probe?.error,
    }
  }
  return { name, usedBytes: 0, limitBytes: 0, expiry: 0, unknown: true, error: probe?.error ?? 'no-quota-source' }
}
