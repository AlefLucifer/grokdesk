#!/usr/bin/env node
/**
 * Darli Panel — local preview harness (development only, not part of any deployment).
 *
 * `packages/worker-core/dist/control.js` is a plain ESM Worker module exporting
 * `{ fetch(request, env, ctx) }`, and the kernel already falls back to in-memory storage when no
 * KV binding exists. So a 60-line Node adapter is enough to run the real control plane — the same
 * code that runs on Cloudflare Pages — and show the Persian console in a browser.
 *
 *    node tools/darli-preview-server.mjs            # http://127.0.0.1:8788/panel
 *    DARLI_PASSWORD=xxxx node tools/darli-preview-server.mjs
 *
 * Nothing here writes to Cloudflare; config lives in memory and dies with the process.
 */
import http from 'node:http'
import { randomUUID } from 'node:crypto'

const PORT = Number(process.env.PORT || 8788)
const HOST = process.env.HOST || '0.0.0.0'

const worker = (await import('../packages/worker-core/dist/control.js')).default

/** Minimal KV stand-in: the control plane works without it, but binding one keeps the code path
 *  identical to production (config persistence, session store, IP pool). */
function memoryKV(seed = {}) {
  const store = new Map(Object.entries(seed))
  return {
    async get(key, type) {
      const v = store.get(key)
      if (v === undefined) return null
      if (type === 'json') { try { return JSON.parse(v) } catch { return null } }
      return v
    },
    async put(key, value) { store.set(key, typeof value === 'string' ? value : JSON.stringify(value)) },
    async delete(key) { store.delete(key) },
    async list() { return { keys: [...store.keys()].map((name) => ({ name })), list_complete: true, cursor: null } },
  }
}

// Dev-only quota seeding: the data plane never runs here (no client tunnels through this
// adapter), so the daily ledger would always read 0 and the failover path could not be reviewed
// in a browser. DARLI_SEED_USAGE_GB writes today's ledger entry directly — the same key the
// kernel uses — so `darli list` / the quota page can be checked end to end.
const quotaSeed = {}
if (process.env.DARLI_SEED_USAGE_GB) {
  const day = new Date().toISOString().slice(0, 10)
  const id = process.env.DARLI_SEED_ACCOUNT_ID || 'self'
  quotaSeed[`QUOTA:${day}:${id}`] = String(Math.round(Number(process.env.DARLI_SEED_USAGE_GB) * 1024 ** 3))
}

const env = {
  KV: memoryKV(quotaSeed),
  PANEL_PASSWORD: process.env.DARLI_PASSWORD || 'darli-preview',
  PANEL_PATH: process.env.DARLI_PANEL_PATH || '/panel',
  UUID: process.env.DARLI_UUID || randomUUID(),
  WS_PATH: '/ws',
  XHTTP_PATH: '/xhttp',
  TRJ_PASS: randomUUID().replace(/-/g, '').slice(0, 24),
  SUB_NAME: 'دارلی',
}

// Quota / multi-account knobs, so the failover path can be exercised locally. Passed through only
// when actually set — an empty string would look like a configured (but invalid) value.
for (const key of ['DAILY_GB', 'DARLI_ACCOUNTS', 'QUOTA_PROBE_TOKEN', 'FAILOVER_ENABLED']) {
  if (process.env[key]) env[key] = process.env[key]
}

console.log('┌──────────────────────────────────────────────────────────┐')
console.log('│  Darli Panel — پیش‌نمایش محلی                              │')
console.log('└──────────────────────────────────────────────────────────┘')
console.log(`  panel      http://${HOST === '0.0.0.0' ? 'localhost' : HOST}:${PORT}${env.PANEL_PATH}`)
console.log(`  password   ${env.PANEL_PASSWORD}`)
console.log(`  uuid       ${env.UUID}`)
console.log(`  subscription  http://localhost:${PORT}/sub/${env.UUID}`)
if (Object.keys(quotaSeed).length) console.log(`  seeded usage  ${process.env.DARLI_SEED_USAGE_GB} GB (${Object.keys(quotaSeed)[0]})`)

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`)
  const chunks = []
  for await (const c of req) chunks.push(c)
  const body = chunks.length ? Buffer.concat(chunks) : undefined

  let response
  try {
    const request = new Request(url, {
      method: req.method,
      headers: req.headers,
      body: body && req.method !== 'GET' && req.method !== 'HEAD' ? body : undefined,
    })
    response = await worker.fetch(request, env, { waitUntil: () => {}, passThroughOnException: () => {} })
  } catch (err) {
    console.error('[preview] worker error:', err && err.stack ? err.stack : err)
    res.writeHead(500, { 'content-type': 'text/plain; charset=utf-8' })
    res.end(String(err && err.message ? err.message : err))
    return
  }

  const headers = {}
  for (const [k, v] of response.headers) headers[k] = v
  res.writeHead(response.status, headers)
  if (response.body) res.end(Buffer.from(await response.arrayBuffer()))
  else res.end()
})

server.listen(PORT, HOST, () => console.log(`[preview] listening on ${HOST}:${PORT}`))
