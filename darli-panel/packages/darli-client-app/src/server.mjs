#!/usr/bin/env node
/**
 * دارلی — اپ کلاینت (رابط گرافیکی اتصال)
 *
 * همین فایل، همان چیزی است که یک کاربر انتظار دارد: لیست گره‌ها از پنل، یک
 * دکمهٔ «اتصال»، و ترافیکِ زندهٔ برنامه‌های سیستمی از داخل اپ. هستهٔ اتصال
 * import شده از `packages/darli-client/dist/core.js` است — همان کدی که CLI و
 * تست‌ها با آن کار می‌کنند؛ پس این‌جا «رابط» است نه یک مسیر دوم.
 *
 * امنیت: اپ روی پورت محلی یک پروکسی باز می‌کند که ترافیک کاربر را ردیف می‌کند.
 * به همین دلیل API با رمز عبور محافظت می‌شود (پیش‌فرض `darli-app`، متغیر محیطی
 * `DARLI_CLIENT_PASSWORD`). اتصال‌های تازه بدون کوکی پذیرفته نمی‌شوند.
 */
import http from 'node:http'
import crypto from 'node:crypto'
import { existsSync, mkdirSync as fsMkdirSync, readFileSync, statSync, writeFileSync as fsWriteFileSync } from 'node:fs'
import { dirname, extname, join, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import * as core from '../../darli-client/dist/core.js'

const HERE = dirname(fileURLToPath(import.meta.url))
const PUBLIC = resolve(HERE, '..', 'public')
const pkg = JSON.parse(readFileSync(resolve(HERE, '..', 'package.json'), 'utf8'))

// ────────────────────────── پیکربندی پروسه ──────────────────────────
function arg(name, fallback) {
  const i = process.argv.indexOf(`--${name}`)
  if (i >= 0 && process.argv[i + 1]) return process.argv[i + 1]
  return fallback
}

const HOST = arg('host', process.env.DARLI_CLIENT_HOST || '0.0.0.0')
const PORT = Number(arg('port', process.env.DARLI_CLIENT_PORT || 8792))
const PASSWORD = process.env.DARLI_CLIENT_PASSWORD || 'darli-app'
const SOCKS_DEFAULT = Number(process.env.DARLI_SOCKS_PORT || 10789)
// ⚠️ پورت ۱۱۰۸۰ را نمی‌گیریم: تست یکپارچگی worker-core
// (`packages/worker-core/test/socks5-integration.test.ts`) روی همان پورت یک
// پروکسی ساختگی انتظار دارد و اگر چیزی آنجا گوش بدهد، آن را SOCKS5 می‌گیرد و
// نتیجه «خطای» گزارش می‌شود. پس پیش‌فرض اپ روی ۱۱۰۸۲ است.
const HTTP_DEFAULT = Number(process.env.DARLI_HTTP_PORT || 11082)
// statePath() خودش DARLI_HOME را می‌شناسد؛ اینجا فقط می‌توان مسیر *فایل* را
// مستقیم داد (دادن دایرکتوری باعث EISDIR می‌شود).
const STATE = arg('state', process.env.DARLI_STATE)

const SESSIONS = new Map()
const MANUAL_PANEL = 'لینک‌های دستی'

/** رقم فارسی برای لاگ و پیام‌ها — رابط نباید رقم لاتین ببیند */
const FA_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹']
function fa(value) {
  return String(value).replace(/\d/g, (d) => FA_DIGITS[Number(d)])
}
const SESSION_TTL_MS = 12 * 60 * 60 * 1000

// ────────────────────────── وضعیت در حافظه ──────────────────────────
/**
 * چرا در حافظه و نه روی دیسک برای هر چیز؟ `state.json` هسته (پنل‌ها و سهمیه)
 * از قبل روی دیسک است و بین CLI و اپ مشترک می‌ماند؛ اما گره‌های انتخاب‌شده،
 * شمارنده‌ها و لاگ، عمرشان به این پروسه است. نوشتن هر بایت ترافیک روی دیسک
 * فقط I/O اضافه است.
 */
const app = {
  state: core.loadState(core.statePath(STATE)),
  nodes: [],
  selectedId: null,
  autoSwitch: true,
  running: null, // { socksPort, httpPort, startedAt, label, socks, http }
  bytes: { up: 0, down: 0 },
  connections: 0,
  logs: [],
  latency: {},
  probesAt: 0,
}

function log(text) {
  app.logs.push({ t: Date.now(), text: String(text).slice(0, 400) })
  if (app.logs.length > 240) app.logs.splice(0, app.logs.length - 240)
  broadcast()
}

function persist() {
  try {
    core.saveState(app.state, core.statePath(STATE))
  } catch (error) {
    log(`✗ ذخیرهٔ وضعیت ناموفق: ${error.message}`)
  }
}

// ────────────────────────── نام فارسی گره ──────────────────────────
/**
 * اسم گره‌ها از اشتراکِ بالادست می‌آید و اغلب چینی است. کاربر ایرانی نباید
 * کاراکتر چینی در رابط ببیند، پس برچسب فارسی ساخته می‌شود و نام خام فقط در
 * `title` می‌ماند (برای عیب‌یابی اپراتور).
 */
function persianLabel(node, index) {
  return core.displayName(node, index)
}

function nodeLabel(indexed) {
  return persianLabel(indexed.node, indexed.index)
}

// ────────────────────────── گره‌ها از پنل‌ها ──────────────────────────
async function refreshPanel(name) {
  const panel = app.state.panels.find((p) => p.name === name)
  if (!panel) throw new Error(`پنل «${name}» پیدا نشد`)
  const result = await core.fetchSubscription(panel, { timeoutMs: 20000 })
  const parsed = core.parseSubscription(result.body)
  // حذف گره‌های قبلی همین پنل و جایگزینی با تازه‌ها
  app.nodes = app.nodes.filter((entry) => entry.panel !== name)
  let index = 0
  for (const node of parsed) {
    app.nodes.push({ id: `${name}#${index}`, panel: name, node, label: '' })
    index++
  }
  for (const entry of app.nodes) entry.label = nodeLabel(entry)
  app.state.lastGood = { ...(app.state.lastGood || {}), [name]: { at: Date.now(), bytes: result.body.length } }
  if (result.redirectedTo) log(`↻ ${name}: حساب فعال جابه‌جا شد → ${result.redirectedTo}`)
  log(`✓ ${name}: ${fa(parsed.length)} گره از اشتراک خوانده شد`)
  persist()
  return parsed.length
}

async function probeUsage(name) {
  const panel = app.state.panels.find((p) => p.name === name)
  if (!panel) return
  const usage = await core.fetchQuota(panel, { timeoutMs: 12000 })
  app.state.usage = { ...app.state.usage, [name]: usage }
  persist()
  return usage
}

// ────────────────────────── لینک دستی ──────────────────────────
/**
 * «افزودن با لینک» — همان کاری که v2rayNG و Araz می‌کنند.
 *
 * چرا لازم است: خیلی وقت‌ها کاربر یک لینک تکی دارد (از تلگرام، از اپراتور) و
 * نمی‌خواهد کل اشتراک را بگیرد. این لینک‌ها در فایل جدا کنار وضعیت هسته
 * می‌نشینند تا با `refresh` پنل‌ها پاک نشوند.
 */
function manualFile() {
  return join(dirname(core.statePath(STATE)), 'manual-links.json')
}

function loadManual() {
  try {
    if (!existsSync(manualFile())) return []
    const parsed = JSON.parse(readFileSync(manualFile(), 'utf8'))
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

function saveManual(links) {
  try {
    const { writeFileSync, mkdirSync } = require_fs()
    mkdirSync(dirname(manualFile()), { recursive: true })
    writeFileSync(manualFile(), JSON.stringify(links, null, 2), 'utf8')
  } catch (error) {
    log(`✗ ذخیرهٔ لینک‌ها ناموفق: ${error.message}`)
  }
}

function require_fs() {
  return { writeFileSync: fsWriteFileSync, mkdirSync: fsMkdirSync }
}

function rebuildManualNodes() {
  app.nodes = app.nodes.filter((entry) => entry.panel !== MANUAL_PANEL)
  const links = loadManual()
  let index = 0
  for (const link of links) {
    const node = core.parseLink(link)
    if (!node) continue
    app.nodes.unshift({ id: `${MANUAL_PANEL}#${index}`, panel: MANUAL_PANEL, node, label: '' })
    index++
  }
  for (const entry of app.nodes) entry.label = nodeLabel(entry)
  return links.length
}

// ────────────────────────── اتصال ──────────────────────────
function pickNode(id) {
  if (id) return app.nodes.find((entry) => entry.id === id) || null
  if (app.selectedId) return app.nodes.find((entry) => entry.id === app.selectedId) || null
  return app.nodes[0] || null
}

/**
 * انتخاب گره برای هر اتصال تازه.
 *
 * اگر «سوییچ خودکار» روشن باشد و سهمیهٔ پنل تمام شده باشد، از همان منطق
 * `selectPanel` هسته استفاده می‌کنیم که CLI هم استفاده می‌کند: چسبندگی به پنل
 * فعلی، و در غیر این صورت اولین پنلِ سرازیرنشده. اتصال‌های باز را نمی‌بندیم —
 * کات‌کردنِ وسط دانلود بدتر از تأخیر در جابه‌جایی است.
 */
function makeResolver(entry) {
  return async () => {
    if (app.autoSwitch && app.state.panels.length > 1) {
      const current = entry ? entry.panel : app.state.current
      const usage = app.state.usage[current]
      if (usage && core.isDrained(usage)) {
        for (const panel of app.state.panels) await probeUsage(panel.name).catch(() => {})
        const selection = core.selectPanel({ panels: app.state.panels, current: app.state.current }, app.state.usage)
        if (selection.name && selection.name !== current) {
          app.state = core.markSwitch(app.state, selection.name)
          const fresh = app.nodes.filter((n) => n.panel === selection.name)
          if (fresh.length) {
            entry = fresh[0]
            app.selectedId = fresh[0].id
            log(`⇉ سهمیهٔ «${current}» تمام شد؛ گره‌ها از «${selection.name}» (${selection.reason})`)
          }
        }
      }
    }
    if (!entry) throw new Error('هیچ گره‌ای انتخاب نشده — اول اشتراک را به‌روز کنید')
    return entry.node
  }
}

async function startConnection({ nodeId, socksPort, httpPort }) {
  if (app.running) throw new Error('اتصال از قبل برقرار است؛ اول قطع کنید')
  const entry = pickNode(nodeId)
  if (!entry) throw new Error('لیست گره‌ها خالی است — پنل اضافه یا اشتراک را به‌روز کنید')
  app.selectedId = entry.id
  app.state.current = entry.panel
  persist()

  const counters = {
    up(bytes) {
      app.bytes.up += bytes
    },
    down(bytes) {
      app.bytes.down += bytes
    },
  }
  const resolve = makeResolver(entry)
  const onEvent = (text) => {
    app.connections++
    log(text)
  }
  const socks = await core.startSocks5({ host: HOST === '0.0.0.0' ? '0.0.0.0' : '127.0.0.1', port: socksPort, resolve, counters, onEvent })
  let proxyHttp = null
  try {
    proxyHttp = await core.startHttpProxy({ host: HOST === '0.0.0.0' ? '0.0.0.0' : '127.0.0.1', port: httpPort, resolve, counters, onEvent })
  } catch (error) {
    await socks.close()
    throw error
  }
  app.bytes = { up: 0, down: 0 }
  app.connections = 0
  app.running = {
    label: entry.label,
    panel: entry.panel,
    socksPort: socks.port,
    httpPort: proxyHttp.port,
    startedAt: Date.now(),
    socks,
    http: proxyHttp,
  }
  log(`▶ اتصال از راه «${entry.label}» برقرار شد`)
  broadcast()
  return app.running
}

async function stopConnection() {
  if (!app.running) return false
  const { socks, http, label } = app.running
  app.running = null
  try {
    await socks.close()
  } catch {}
  try {
    if (http) await http.close()
  } catch {}
  log(`■ اتصال قطع شد — «${label}»`)
  broadcast()
  return true
}

// ────────────────────────── رویدادهای زنده (SSE) ──────────────────────────
const watchers = new Set()
let dirty = false

function broadcast() {
  dirty = true
}

function snapshot() {
  return {
    version: pkg.version,
    connected: Boolean(app.running),
    running: app.running
      ? {
          label: app.running.label,
          panel: app.running.panel,
          socksPort: app.running.socksPort,
          httpPort: app.running.httpPort,
          uptimeMs: Date.now() - app.running.startedAt,
        }
      : null,
    bytes: app.bytes,
    connections: app.connections,
    autoSwitch: app.autoSwitch,
    selectedId: app.selectedId,
    panels: app.state.panels.map((panel) => {
      const usage = app.state.usage[panel.name]
      return {
        name: panel.name,
        url: panel.url,
        hasToken: Boolean(panel.token),
        active: app.state.current === panel.name,
        usage: usage
          ? {
              usedBytes: usage.usedBytes,
              limitBytes: usage.limitBytes,
              unknown: usage.unknown,
              secondsToReset: usage.secondsToReset || 0,
              drained: core.isDrained(usage),
              percent: usage.limitBytes ? Math.min(100, Math.round((usage.usedBytes / usage.limitBytes) * 100)) : 0,
            }
          : null,
        nodes: app.nodes.filter((entry) => entry.panel === panel.name).length,
      }
    }),
    nodes: app.nodes.map((entry) => ({
      id: entry.id,
      panel: entry.panel,
      label: entry.label,
      rawName: entry.node.name || '',
      protocol: entry.node.protocol,
      network: entry.node.network || 'ws',
      security: entry.node.security || 'tls',
      server: entry.node.server,
      port: entry.node.port,
      latency: app.latency[entry.id] ?? null,
    })),
    latency: { at: app.probesAt, ok: Object.values(app.latency).filter((v) => v >= 0).length, total: Object.keys(app.latency).length },
    logs: app.logs.slice(-120),
  }
}

// ────────────────────────── HTTP ──────────────────────────
const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.json': 'application/json; charset=utf-8',
}

function send(res, status, body, headers = {}) {
  const payload = typeof body === 'string' || Buffer.isBuffer(body) ? body : JSON.stringify(body)
  res.writeHead(status, { 'content-length': Buffer.byteLength(payload), 'cache-control': 'no-store', ...headers })
  res.end(payload)
}

function readJson(req) {
  return new Promise((resolveRead, reject) => {
    let size = 0
    const chunks = []
    req.on('data', (chunk) => {
      size += chunk.length
      if (size > 1024 * 1024) {
        reject(new Error('درخواست بزرگ‌تر از ۱ مگابایت است'))
        req.destroy()
        return
      }
      chunks.push(chunk)
    })
    req.on('end', () => {
      if (!chunks.length) return resolveRead({})
      try {
        resolveRead(JSON.parse(Buffer.concat(chunks).toString('utf8')))
      } catch {
        reject(new Error('بدنهٔ JSON معتبر نیست'))
      }
    })
    req.on('error', reject)
  })
}

function cookieToken(req) {
  const raw = req.headers.cookie || ''
  for (const part of raw.split(';')) {
    const [k, v] = part.trim().split('=')
    if (k === 'darli_client' && v) return v
  }
  return null
}

function authorized(req) {
  const token = cookieToken(req)
  if (!token || !SESSIONS.has(token)) return false
  const session = SESSIONS.get(token)
  if (!session || session.expires < Date.now()) {
    SESSIONS.delete(token)
    return false
  }
  return true
}

function serveStatic(pathname, res) {
  const rel = pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, '')
  const file = resolve(PUBLIC, rel)
  // محافظت مسیر: هیچ‌چیز بیرون از public/ سرو نمی‌شود
  if (file !== PUBLIC && !file.startsWith(PUBLIC + sep)) return send(res, 403, 'دسترسی غیرمجاز')
  if (!existsSync(file) || !statSync(file).isFile()) return send(res, 404, 'یافت نشد')
  send(res, 200, readFileSync(file), { 'content-type': MIME[extname(file)] || 'application/octet-stream' })
}

async function handleApi(req, res, pathname) {
  const body = req.method === 'POST' ? await readJson(req) : {}
  if (pathname === '/api/login') {
    const password = String(body.password || '')
    const expected = crypto.createHash('sha256').update(PASSWORD).digest('hex')
    const given = crypto.createHash('sha256').update(password).digest('hex')
    const ok = crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(given))
    if (!ok) return send(res, 401, { ok: false, error: 'رمز نادرست است' })
    const token = crypto.randomBytes(24).toString('hex')
    SESSIONS.set(token, { expires: Date.now() + SESSION_TTL_MS })
    return send(res, 200, { ok: true }, {
      'set-cookie': `darli_client=${token}; Path=/; HttpOnly; SameSite=Lax; Max-Age=${SESSION_TTL_MS / 1000}`,
    })
  }
  if (pathname === '/api/logout') {
    const token = cookieToken(req)
    if (token) SESSIONS.delete(token)
    return send(res, 200, { ok: true }, { 'set-cookie': 'darli_client=; Path=/; Max-Age=0' })
  }
  if (pathname === '/api/ping') {
    return send(res, 200, { ok: true, authorized: authorized(req) })
  }
  if (!authorized(req)) return send(res, 401, { ok: false, error: 'نیاز به ورود' })

  switch (pathname) {
    case '/api/state':
      return send(res, 200, snapshot())
    case '/api/stream': {
      res.writeHead(200, {
        'content-type': 'text/event-stream; charset=utf-8',
        'cache-control': 'no-store',
        connection: 'keep-alive',
      })
      const sendFrame = () => res.write(`data: ${JSON.stringify(snapshot())}\n\n`)
      sendFrame()
      watchers.add(res)
      req.on('close', () => watchers.delete(res))
      return
    }
    case '/api/panel/add': {
      const name = String(body.name || '').trim()
      const url = String(body.url || '').trim()
      const token = String(body.token || '').trim()
      if (!name) return send(res, 400, { ok: false, error: 'نام پنل لازم است' })
      if (!core.isHttpUrl(url)) return send(res, 400, { ok: false, error: 'آدرس پنل باید با http:// یا https:// شروع شود' })
      if (!token) return send(res, 400, { ok: false, error: 'توکن اشتراک لازم است' })
      app.state = core.upsertPanel(app.state, {
        name,
        url: url.replace(/\/+$/, ''),
        token,
        probeToken: String(body.probeToken || '').trim() || token,
        note: String(body.note || '').trim() || undefined,
      })
      persist()
      await probeUsage(name).catch((error) => log(`✗ سهمیهٔ ${name}: ${error.message}`))
      const count = await refreshPanel(name).catch((error) => {
        log(`✗ اشتراک ${name}: ${error.message}`)
        return 0
      })
      return send(res, 200, { ok: true, nodes: count })
    }
    case '/api/panel/refresh': {
      const name = String(body.name || '')
      const count = await refreshPanel(name)
      await probeUsage(name).catch(() => {})
      return send(res, 200, { ok: true, nodes: count })
    }
    case '/api/panel/remove': {
      const name = String(body.name || '')
      app.state = core.removePanel(app.state, name)
      app.nodes = app.nodes.filter((entry) => entry.panel !== name)
      persist()
      log(`− پنل «${name}» حذف شد`)
      return send(res, 200, { ok: true })
    }
    case '/api/links/add': {
      const raw = String(body.links || '')
      const lines = raw
        .split(/[\n\r;]+/)
        .map((line) => line.trim())
        .filter(Boolean)
      if (!lines.length) return send(res, 400, { ok: false, error: 'لینکی نوشته نشده' })
      const good = []
      for (const line of lines) {
        const node = core.parseLink(line)
        if (!node) continue
        good.push(line)
      }
      if (!good.length) return send(res, 400, { ok: false, error: 'هیچ لینکی معتبر نبود (vless:// یا trojan://)' })
      const existing = loadManual()
      const merged = [...good, ...existing.filter((line) => !good.includes(line))]
      saveManual(merged)
      const count = rebuildManualNodes()
      log(`✚ ${fa(good.length)} لینک افزوده شد — مجموعاً ${fa(count)} گره دستی`)
      broadcast()
      return send(res, 200, { ok: true, added: good.length, total: count })
    }
    case '/api/links/clear': {
      saveManual([])
      rebuildManualNodes()
      log('− همهٔ لینک‌های دستی پاک شد')
      broadcast()
      return send(res, 200, { ok: true })
    }
    case '/api/selftest': {
      // «تست از داخل اپ»: یک درخواست HTTP را مستقیم از تونل می‌فرستد و نتیجه را
      // نشان می‌دهد. این همان چیزی است که کاربر برای اطمینان لازم دارد و به
      // تنظیم پروکسی در سیستم‌عامل نیازی ندارد.
      const raw = String(body.url || '').trim() || 'http://pypi.org/'
      let url
      try {
        url = new URL(raw)
      } catch {
        return send(res, 400, { ok: false, error: 'نشانی معتبر نیست' })
      }
      const entry = pickNode(body.nodeId ? String(body.nodeId) : null)
      if (!entry) return send(res, 400, { ok: false, error: 'گره‌ای انتخاب نشده' })
      const port = Number(url.port) || (url.protocol === 'https:' ? 443 : 80)
      const started = Date.now()
      try {
        const tunnel = await core.openTunnel(entry.node, { host: url.hostname, port }, { allowInsecureTls: true })
        let received = Buffer.alloc(0)
        let reason = ''
        const done = new Promise((resolveDone) =>
          tunnel.onEnd((info) => {
            reason = info.reason || (info.code === 1006 ? 'بسته شدن غیرعادی' : `کد ${info.code}`)
            resolveDone(null)
          })
        )
        tunnel.write(
          new TextEncoder().encode(
            `GET ${url.pathname}${url.search} HTTP/1.1\r\nHost: ${url.hostname}\r\nUser-Agent: DarliClient/1.0\r\nConnection: close\r\n\r\n`
          )
        )
        await new Promise((resolveWait) => {
          tunnel.onData((bytes) => {
            if (received.length < 2 * 1024 * 1024) received = Buffer.concat([received, Buffer.from(bytes)])
            resolveWait(null)
          })
          setTimeout(resolveWait, 12000)
        })
        await Promise.race([done, new Promise((r) => setTimeout(r, 1200))])
        tunnel.close()
        const head = received.subarray(0, 200).toString('latin1')
        const statusLine = (head.split('\r\n')[0] || '').trim()
        const status = Number(/HTTP\/\d\.\d (\d{3})/.exec(statusLine)?.[1] || '0')
        app.bytes.down += received.length
        log(`⌁ تست «${entry.label}»: ${statusLine || '(بی‌پاسخ)'} — ${fa(received.length)} بایت در ${fa(Date.now() - started)}ms`)
        broadcast()
        if (!received.length) return send(res, 200, { ok: false, status: 0, bytes: 0, ms: Date.now() - started, error: reason || 'بایتی برنگشت' })
        return send(res, 200, { ok: true, status, bytes: received.length, ms: Date.now() - started, statusLine })
      } catch (error) {
        const message = error instanceof Error ? error.message : String(error)
        log(`✗ تست «${entry.label}»: ${message}`)
        broadcast()
        return send(res, 200, { ok: false, error: message, ms: Date.now() - started })
      }
    }
    case '/api/nodes/probe': {
      const targets = app.nodes.map((entry) => entry.node)
      if (!targets.length) return send(res, 200, { ok: true, results: [] })
      const started = Date.now()
      const results = await core.probeNodes(targets, { concurrency: 8, timeoutMs: 4000 })
      const byName = new Map(results.map((r) => [r.name || `${r.server}:${r.port}`, r]))
      for (const entry of app.nodes) {
        const key = entry.node.name || `${entry.node.server}:${entry.node.port}`
        const result = byName.get(key)
        app.latency[entry.id] = result && result.ok ? Math.round(result.totalMs ?? -1) : -1
      }
      app.probesAt = started
      log(`⌁ سنجش ${fa(results.length)} گره در ${fa(Math.round((Date.now() - started) / 100) / 10)} ثانیه`)
      broadcast()
      return send(res, 200, { ok: true, at: app.probesAt })
    }
    case '/api/connect': {
      const running = await startConnection({
        nodeId: body.nodeId ? String(body.nodeId) : null,
        socksPort: Number(body.socksPort) || SOCKS_DEFAULT,
        httpPort: Number(body.httpPort) || HTTP_DEFAULT,
      })
      return send(res, 200, { ok: true, label: running.label })
    }
    case '/api/disconnect': {
      await stopConnection()
      return send(res, 200, { ok: true })
    }
    case '/api/select': {
      const id = String(body.nodeId || '')
      const entry = app.nodes.find((n) => n.id === id)
      if (!entry) return send(res, 404, { ok: false, error: 'گره پیدا نشد' })
      app.selectedId = id
      app.state.current = entry.panel
      app.state = core.markSwitch(app.state, entry.panel)
      persist()
      log(`◇ گرهٔ انتخابی: «${entry.label}»`)
      broadcast()
      return send(res, 200, { ok: true })
    }
    case '/api/autoswitch': {
      app.autoSwitch = Boolean(body.value)
      log(app.autoSwitch ? '⇄ سوییچ خودکار پنل: روشن' : '⇄ سوییچ خودکار پنل: خاموش')
      broadcast()
      return send(res, 200, { ok: true, value: app.autoSwitch })
    }
    case '/api/usage': {
      for (const panel of app.state.panels) await probeUsage(panel.name).catch(() => {})
      broadcast()
      return send(res, 200, { ok: true })
    }
    default:
      return send(res, 404, { ok: false, error: 'مسیر ناشناخته' })
  }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', 'http://local.invalid')
  const pathname = url.pathname
  try {
    if (pathname.startsWith('/api/')) {
      if (req.method !== 'GET' && req.method !== 'POST') return send(res, 405, 'method not allowed')
      return await handleApi(req, res, pathname)
    }
    if (req.method !== 'GET') return send(res, 405, 'method not allowed')
    return serveStatic(pathname, res)
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error)
    log(`✗ ${pathname} — ${message}`)
    return send(res, 500, { ok: false, error: message }, { 'content-type': 'application/json; charset=utf-8' })
  }
})

// یک بک‌گراندِ سبک: سهمیه را هر ۳ دقیقه تازه می‌کند تا نوار حجم همیشه درست باشد
const ticker = setInterval(() => {
  if (dirty) {
    dirty = false
    const frame = `data: ${JSON.stringify(snapshot())}\n\n`
    for (const res of watchers) {
      try {
        res.write(frame)
      } catch {
        watchers.delete(res)
      }
    }
  }
}, 900)

const usageTimer = setInterval(() => {
  for (const panel of app.state.panels) probeUsage(panel.name).catch(() => {})
}, 180000)

server.listen(PORT, HOST, () => {
  console.log(`\nدارلی کلاینت  v${pkg.version}`)
  console.log(`  رابط:  http://${HOST === '0.0.0.0' ? '127.0.0.1' : HOST}:${PORT}`)
  console.log(`  پورت‌های محلی پروکسی: SOCKS5 ${SOCKS_DEFAULT} · HTTP ${HTTP_DEFAULT}`)
  console.log(`  وضعیت: ${core.statePath(STATE)}\n`)
  rebuildManualNodes()
  // اگر پنلی از قبل ثبت شده، گره‌هایش را بی‌درنگ بار می‌کنیم
  for (const panel of app.state.panels) {
    refreshPanel(panel.name).catch((error) => log(`✗ ${panel.name}: ${error.message}`))
    probeUsage(panel.name).catch(() => {})
  }
})

function shutdown() {
  clearInterval(ticker)
  clearInterval(usageTimer)
  void (async () => {
    await stopConnection()
    server.close(() => process.exit(0))
    setTimeout(() => process.exit(0), 1500)
  })()
}
process.on('SIGINT', shutdown)
process.on('SIGTERM', shutdown)
