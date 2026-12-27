/**
 * Client state file: `~/.config/darli/client.json` (or `$DARLI_HOME/client.json`).
 *
 * Written atomically (tmp + rename) because `watch` rewrites it on every rotation while the user
 * may be running `list`/`refresh` at the same moment. Torn JSON there would look like "all my
 * panels disappeared", which is the one failure a proxy client must never produce.
 */
import { mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs'
import { homedir } from 'node:os'
import { dirname, join, resolve } from 'node:path'
import type { ClientState, PanelConfig } from './quota.js'

export const STATE_VERSION = 1

export function statePath(explicit?: string): string {
  if (explicit) return resolve(explicit)
  const base = process.env.DARLI_HOME || join(homedir(), '.config', 'darli')
  return join(base, 'client.json')
}

export function emptyState(): ClientState {
  return { panels: [], current: null, switchedAt: 0, usage: {}, lastGood: {} }
}

/**
 * Load, tolerating an absent file. Anything structurally wrong is reported by throwing:
 * a corrupted state file must not silently reset the user's panel list.
 */
export function loadState(path = statePath()): ClientState {
  let raw: string
  try {
    raw = readFileSync(path, 'utf8')
  } catch (err) {
    if ((err as NodeJS.ErrnoException).code === 'ENOENT') return emptyState()
    throw err
  }
  let parsed: unknown
  try {
    parsed = JSON.parse(raw)
  } catch {
    throw new Error(`state file is not valid JSON: ${path} (repair or delete it)`)
  }
  return normalizeState(parsed)
}

/** Defensive normalisation: unknown keys dropped, bad panels skipped */
export function normalizeState(parsed: unknown): ClientState {
  const base = emptyState()
  if (!parsed || typeof parsed !== 'object') return base
  const o = parsed as Record<string, unknown>
  const panels = Array.isArray(o.panels) ? o.panels : []
  const out: ClientState = {
    ...base,
    panels: panels
      .map((item): PanelConfig | null => {
        if (!item || typeof item !== 'object') return null
        const p = item as Record<string, unknown>
        const name = String(p.name ?? '').trim()
        const url = String(p.url ?? '').trim()
        const token = String(p.token ?? '').trim()
        if (!name || !isHttpUrl(url) || !token) return null
        const probeToken = String(p.probeToken ?? '').trim()
        const cfg: PanelConfig = { name, url: url.replace(/\/+$/, ''), token }
        if (probeToken) cfg.probeToken = probeToken
        if (p.note) cfg.note = String(p.note)
        return cfg
      })
      .filter((x): x is PanelConfig => x !== null),
    usage: (o.usage && typeof o.usage === 'object' ? o.usage : {}) as ClientState['usage'],
    current: typeof o.current === 'string' ? o.current : null,
    switchedAt: typeof o.switchedAt === 'number' ? o.switchedAt : 0,
    lastGood: (o.lastGood && typeof o.lastGood === 'object' ? o.lastGood : {}) as ClientState['lastGood'],
  }
  if (out.current && !out.panels.some((p) => p.name === out.current)) out.current = null
  return out
}

export function isHttpUrl(value: string): boolean {
  return /^https?:\/\/[^\s/?#]+/i.test(value)
}

export function saveState(state: ClientState, path = statePath()): void {
  mkdirSync(dirname(path), { recursive: true })
  const tmp = `${path}.tmp-${process.pid}`
  writeFileSync(tmp, JSON.stringify({ version: STATE_VERSION, ...state }, null, 2), 'utf8')
  renameSync(tmp, path)
}

export function upsertPanel(state: ClientState, panel: PanelConfig): ClientState {
  const index = state.panels.findIndex((p) => p.name === panel.name)
  const panels = [...state.panels]
  if (index >= 0) panels[index] = panel
  else panels.push(panel)
  return { ...state, panels, current: state.current ?? panel.name }
}

export function removePanel(state: ClientState, name: string): ClientState {
  const panels = state.panels.filter((p) => p.name !== name)
  const usage = { ...state.usage }
  delete usage[name]
  return {
    ...state,
    panels,
    usage,
    current: state.current === name ? (panels[0]?.name ?? null) : state.current,
  }
}

/** Record a rotation so `watch` can back off and the log can show when it happened */
export function markSwitch(state: ClientState, name: string, now = Date.now()): ClientState {
  return { ...state, current: name, switchedAt: now }
}
