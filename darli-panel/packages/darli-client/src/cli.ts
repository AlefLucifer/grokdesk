/**
 * darli — دارلی کلاینت (line-command client for a Darli Panel deployment).
 *
 * Subcommands (all state lives in `~/.config/darli/client.json`):
 *
 *   add     register a panel/account (name, url, subscription token, optional probe token)
 *   remove  forget a panel
 *   list    show the pool with today's usage and which account is serving
 *   status  machine-readable view (`--json`) of the same thing
 *   switch  force the active account
 *   refresh download the active subscription and write it out
 *   bench   measure TCP/TLS latency of the nodes in the active subscription
 *   watch   keep running: refresh quota, rotate automatically when an account drains
 *   connect run a local SOCKS5 + HTTP proxy that tunnels through the panel's nodes
 *
 * No third-party runtime dependency: the whole client runs on Node built-ins + global fetch.
 */
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { parseLink, parseSubscription, describeNode,
  displayName, type NodeInfo } from './nodes.js'
import {
  formatBytes,
  formatCountdown,
  isDrained,
  nextCheckMs,
  remainingRatio,
  selectPanel,
  type ClientState,
  type PanelConfig,
  type PanelUsage,
} from './quota.js'
import { fetchQuota, fetchSubscription, mergeUsage, subscriptionUrl } from './http.js'
import { loadState, markSwitch, removePanel, saveState, statePath, upsertPanel } from './state.js'
import { probeNodes, rankResults } from './bench.js'
import { openTunnel } from './tunnel.js'
import { startHttpProxy, startSocks5, type ProxyServer } from './proxy.js'

interface Flags {
  [key: string]: string | boolean
}

function parseFlags(argv: string[]): { positional: string[]; flags: Flags } {
  const positional: string[] = []
  const flags: Flags = {}
  for (let i = 0; i < argv.length; i++) {
    const token = argv[i]!
    if (!token.startsWith('--')) {
      positional.push(token)
      continue
    }
    const eq = token.indexOf('=')
    if (eq > 0) {
      flags[token.slice(2, eq)] = token.slice(eq + 1)
      continue
    }
    const next = argv[i + 1]
    if (next && !next.startsWith('--')) {
      flags[token.slice(2)] = next
      i += 1
    } else {
      flags[token.slice(2)] = true
    }
  }
  return { positional, flags }
}

const HELP = `darli — دارلی کلاینت

  darli add --name <برچسب> --url <https://panel> --token <توکن-اشتراک> [--probe <توکن-سهمیه>] [--out <file>]
  darli remove --name <برچسب>
  darli list [--json]
  darli status [--json]
  darli switch --name <برچسب>
  darli refresh [--target clash|base64|sing-box] [--out <file>] [--quiet]
  darli bench [--limit 20] [--timeout 3000] [--concurrency 8]
  darli watch [--interval 60] [--out <file>]
  darli connect [--socks 127.0.0.1:1080] [--http 127.0.0.1:18080] [--node <شماره|نام>]
                [--insecure] [--quiet]           اتصال واقعی: ترافیک از گرهٔ پنل رد می‌شود
  darli connect --link "vless://…" [--socks …]   اتصال با لینک دستی (بدون خواندن اشتراک)
  darli connect --test http://example.com/ [--node N]   یک درخواست، بعد تمام می‌شود (برای آزمودن)

فایل وضعیت: \${DARLI_HOME:-~/.config/darli}/client.json
  «سهمیهٔ روزانه» را همان پنل تعیین می‌کند (dailyGB در تنظیمات). اگر کلاینت عددی نشان
  می‌دهد، از سرور خوانده شده؛ اگر — است، یعنی پنل سقفی تعریف نکرده یا توکن سهمیه تنظیم نشده است.`

function fail(message: string): never {
  process.stderr.write(`✗ ${message}\n`)
  process.exitCode = 1
  throw new Error(message)
}

function requirePanel(state: ClientState, name?: string): PanelConfig {
  const target = name ?? state.current ?? state.panels[0]?.name
  const panel = state.panels.find((p) => p.name === target)
  if (!panel) fail(target ? `پنلی با نام «${target}» ثبت نشده` : 'هیچ پنلی ثبت نشده؛ با darli add اضافه کنید')
  return panel!
}

async function collectUsage(state: ClientState, opts: { probe?: boolean } = {}): Promise<Record<string, PanelUsage>> {
  const usage: Record<string, PanelUsage> = {}
  for (const panel of state.panels) {
    let probe: PanelUsage | null = null
    if (opts.probe !== false && panel.probeToken) probe = await fetchQuota(panel, { timeoutMs: 8000 })
    let sub: Awaited<ReturnType<typeof fetchSubscription>> | null = null
    if (!probe || probe.unknown) {
      try {
        sub = await fetchSubscription(panel, { target: 'base64', timeoutMs: 15000 })
      } catch {
        sub = null
      }
    }
    usage[panel.name] = mergeUsage(probe, sub, panel.name)
  }
  return usage
}

function usageLine(panel: PanelConfig, usage: PanelUsage | undefined, active: boolean): string {
  const mark = active ? '●' : '○'
  if (!usage || usage.unknown) {
    return `${mark} ${panel.name.padEnd(18)} سهمیه: نامشخص (${usage?.error ?? 'بدون خواندن'})  ${panel.url}`
  }
  const limit = usage.limitBytes ? `${formatBytes(usage.usedBytes)} / ${formatBytes(usage.limitBytes)}` : `${formatBytes(usage.usedBytes)} / بدون سقف`
  const ratio = remainingRatio(usage)
  const left = Number.isFinite(ratio) ? `، باقی‌مانده ${Math.round(ratio * 100)}٪` : ''
  const reset = usage.secondsToReset ? `، بازنشانی ${formatCountdown(usage.secondsToReset)}` : ''
  return `${mark} ${panel.name.padEnd(18)} ${limit.padEnd(26)}${left}${reset}  ${panel.url}`
}

function writeOut(file: string, content: string): void {
  const target = resolve(file)
  mkdirSync(dirname(target), { recursive: true })
  writeFileSync(target, content, 'utf8')
}

async function cmdAdd(flags: Flags): Promise<void> {
  const name = String(flags.name ?? '').trim()
  const url = String(flags.url ?? '').trim()
  const token = String(flags.token ?? '').trim()
  if (!name || !url || !token) fail('نام، نشانی و توکن لازم است (add --name … --url … --token …)')
  const state = loadState()
  const panel: PanelConfig = { name, url: url.replace(/\/+$/, ''), token }
  const probe = String(flags.probe ?? '').trim()
  if (probe) panel.probeToken = probe
  if (flags.note) panel.note = String(flags.note)
  const next = upsertPanel(state, panel)
  saveState(next)
  process.stdout.write(`✓ «${name}» افزوده شد — ${statePath()}\n`)
  process.stdout.write(`  نشانی اشتراک: ${subscriptionUrl(panel)}\n`)
  if (!probe) {
    process.stdout.write('  برای دیدن سهمیه، یا در پنل dailyGB را تعریف کنید یا --probe را بدهید.\n')
  }
}

async function cmdList(flags: Flags): Promise<void> {
  const state = loadState()
  const usage = flags['no-probe'] ? state.usage : await collectUsage(state, { probe: true })
  const picked = selectPanel(state, usage)
  if (flags.json) {
    process.stdout.write(JSON.stringify({ current: picked.name, allDrained: picked.allDrained, usage, panels: state.panels }, null, 2) + '\n')
    return
  }
  if (state.panels.length === 0) {
    process.stdout.write('هنوز پنلی ثبت نشده. با darli add اضافه کنید.\n')
    return
  }
  process.stdout.write(`پنل‌های ثبت‌شده (${state.panels.length}) — فعال: ${picked.name}\n\n`)
  for (const panel of state.panels) {
    process.stdout.write(usageLine(panel, usage[panel.name], panel.name === picked.name) + '\n')
  }
  if (picked.allDrained) {
    process.stdout.write('\n⚠ همهٔ حساب‌ها سقف امروز را رد کرده‌اند؛ روی «۰۰:۰۰ UTC» صبر کنید یا سقف را در پنل بالا ببرید.\n')
  }
}

async function cmdSwitch(flags: Flags): Promise<void> {
  const state = loadState()
  const name = String(flags.name ?? '').trim()
  if (!name) fail('نام پنل را بدهید: darli switch --name …')
  if (!state.panels.some((p) => p.name === name)) fail(`پنلی با نام «${name}» ثبت نشده`)
  saveState(markSwitch(state, name))
  process.stdout.write(`✓ پنل فعال شد: ${name}\n`)
  await cmdRefresh({ ...flags, quiet: true }, [])
}

async function cmdRefresh(flags: Flags, position: string[]): Promise<void> {
  const state = loadState()
  const usage = flags['no-probe'] ? state.usage : await collectUsage(state, { probe: true })
  const picked = selectPanel(state, usage)
  const panel = requirePanel(state, String(flags.name ?? '') || picked.name)
  const out = String(flags.out ?? '~/.config/darli/subscriptions/active.txt')
  const target = String(flags.target ?? 'base64')
  try {
    const result = await fetchSubscription(panel, { target: target === 'clash' ? 'clash' : 'base64', timeoutMs: 20000 })
    const nodes = parseSubscription(result.body)
    writeOut(out === '~' ? out : out.replace(/^~/, process.env.HOME ?? ''), result.body)
    const nextUsage = mergeUsage(usage[panel.name] ?? null, result, panel.name)
    let next: ClientState = {
      ...state,
      usage: { ...usage, [panel.name]: nextUsage },
      current: panel.name,
      switchedAt: state.current === panel.name ? state.switchedAt : Date.now(),
      lastGood: { ...(state.lastGood ?? {}), [panel.name]: { at: Date.now(), bytes: Buffer.byteLength(result.body) } },
    }
    // The panel told us it moved on (302) — record the panel that is actually serving, and say so:
    // printing «30 nodes from X» when the bytes came from Y would hide the one event the user
    // installed this client to watch.
    let servedBy = panel.name
    if (result.redirectedTo) {
      const other = state.panels.find((p) => result.redirectedTo!.startsWith(p.url))
      servedBy = other?.name ?? result.redirectedTo
      process.stdout.write(`↪ ${panel.name} سهمیهٔ امروز را تمام کرده بود؛ محتوا از ${servedBy} گرفته شد\n`)
      if (other) next = markSwitch(next, other.name)
    }
    saveState(next)
    if (!flags.quiet) {
      process.stdout.write(`✓ ${nodes.length} گره از «${servedBy}» → ${out}\n`)
      process.stdout.write(usageLine(requirePanel(next, servedBy), next.usage[servedBy], true) + '\n')
    }
    if (position[0] === '--print') nodes.forEach((n) => process.stdout.write(`  ${describeNode(n)}  ${n.name}\n`))
  } catch (err) {
    fail(`refresh ناموفق: ${err instanceof Error ? err.message : String(err)}`)
  }
}

async function cmdBench(flags: Flags): Promise<void> {
  const state = loadState()
  const panel = requirePanel(state, String(flags.name ?? '') || undefined)
  const out = String(flags.cache ?? '')
  let body: string | null = out ? safeRead(out) : null
  if (!body) {
    try {
      body = (await fetchSubscription(panel, { target: 'base64', timeoutMs: 20000 })).body
    } catch (err) {
      fail(`خواندن اشتراک ناموفق: ${err instanceof Error ? err.message : String(err)}`)
    }
  }
  const nodes = parseSubscription(body ?? '')
  if (nodes.length === 0) fail('در این اشتراک گره‌ای پیدا نشد')
  const limit = Math.max(1, Number(flags.limit ?? 20) || 20)
  const sample = nodes.slice(0, limit)
  process.stdout.write(`سنجش ${sample.length} گره (همروندی ${Number(flags.concurrency ?? 8)})…\n`)
  const results = rankResults(await probeNodes(sample, {
    timeoutMs: Number(flags.timeout ?? 3000) || 3000,
    concurrency: Number(flags.concurrency ?? 8) || 8,
  }))
  for (const r of results) {
    const ms = r.totalMs ?? r.tcpMs
    process.stdout.write(
      `${r.ok ? '✓' : '✗'} ${(ms === null ? '—' : `${ms}ms`).padStart(8)}  ${r.name.slice(0, 42).padEnd(42)}  ${r.error ?? ''}\n`
    )
  }
  const ok = results.filter((r) => r.ok)
  if (ok.length) {
    const best = ok[0]!
    const worst = ok[ok.length - 1]!
    process.stdout.write(`\nبهترین: ${best.name} (${best.totalMs}ms) — بدترین: ${worst.name} (${worst.totalMs}ms)\n`)
  }
}

function safeRead(file: string): string | null {
  try {
    return require('node:fs').readFileSync(file, 'utf8') as string
  } catch {
    return null
  }
}

/* ------------------------------------------------------------------ */
/* connect — کلاینت واقعی (تونل از گره‌های پنل)                          */
/* ------------------------------------------------------------------ */

/** پیوند را می‌شکافد تا ورودی‌های `--socks/--http` هم به شکل `host:port` داده شوند */
function splitEndpoint(value: unknown, fallbackPort: number, fallbackHost: string): { host: string; port: number } {
  const raw = String(value ?? '').trim()
  if (!raw) return { host: fallbackHost, port: fallbackPort }
  const colon = raw.lastIndexOf(':')
  if (colon <= 0) return { host: raw, port: fallbackPort }
  const host = raw.slice(0, colon)
  const port = Number(raw.slice(colon + 1))
  return { host: host || fallbackHost, port: Number.isFinite(port) ? port : fallbackPort }
}

/**
 * گره‌هایی که این نسخه می‌تواند باز کند: VLESS/Trojan روی WebSocket.
 * XHTTP/gRPC در فهرست می‌مانند ولی رد می‌شوند — پس کاربر می‌بیند چرا.
 */
function connectableNodes(nodes: NodeInfo[]): NodeInfo[] {
  return nodes.filter((n) => (n.protocol === 'vless' || n.protocol === 'trojan') && ['ws', 'websocket', ''].includes((n.network || '').toLowerCase()))
}

async function loadNodes(panel: PanelConfig, flags: Flags): Promise<NodeInfo[]> {
  const result = await fetchSubscription(panel, { target: 'base64', timeoutMs: 25000 })
  return parseSubscription(result.body)
}

function pickNode(nodes: NodeInfo[], wanted: string | boolean | undefined): NodeInfo {
  const list = connectableNodes(nodes)
  if (list.length === 0) {
    fail('هیچ گرهٔ WebSocket قابل‌اتصالی در اشتراک نیست (این نسخه VLESS/Trojan روی WS را می‌پذیرد)')
  }
  const key = String(wanted ?? '').trim()
  if (!key) return list[0]!
  if (/^\d+$/.test(key)) {
    const index = Number(key) - 1
    if (index >= 0 && index < list.length) return list[index]!
    fail(`شمارهٔ گرهٔ ${key} وجود ندارد (تا ${list.length})`)
  }
  const named = list.find((n) => n.name === key)
  if (!named) fail(`گره‌ای با نام «${key}» پیدا نشد`)
  return named!
}

async function cmdConnect(flags: Flags): Promise<void> {
  // `--link <vless://…|trojan://…>` مسیر را دور می‌زند: همان کاری که v2rayN با
  // «افزودن لینک دستی» می‌کند. برای تست لوکال و برای گره‌ای که پنلش در دسترس نیست.
  const manual = String(flags.link ?? '').trim() || (flags.linkFile ? readFileSync(String(flags.linkFile), 'utf8') : '')
  const state0 = loadState()
  const usage = state0.panels.length > 0 ? await collectUsage(state0, { probe: true }) : {}
  const picked = selectPanel(state0, usage)
  let state = picked.name ? markSwitch({ ...state0, usage }, picked.name) : { ...state0, usage }
  let panel = state.panels.length > 0 ? requirePanel(state, picked.name) : null
  let nodes = manual ? [parseLink(manual)].filter(Boolean) as NodeInfo[] : await loadNodes(panel!, flags)
  if (nodes.length === 0) fail('اشتراک خالی است یا لینکی داده نشده (--link …)')
  let node = pickNode(nodes, flags.node)
  const insecure = Boolean(flags.insecure)

  const line = (text: string) => {
    if (!flags.quiet) process.stdout.write(`${text}\n`)
  }
  const activeUsage = panel ? state.usage[panel.name] : undefined
  line(`✓ گره: ${describeNode(node)}  «${displayName(node)}»`)
  line(
    panel ? `✓ پنل فعال: ${panel.name}` + 
      (activeUsage && !activeUsage.unknown && activeUsage.limitBytes > 0
        ? ` — ${formatBytes(activeUsage.usedBytes)} / ${formatBytes(activeUsage.limitBytes)} مصرف امروز`
        : ' — بدون سقف روزانه ثبت‌شده')
      : '✓ گره دستی (بدون پنل ثبت‌شده) — جابه‌جایی خودکار خاموش'
  )
  if (connectableNodes(nodes).length < nodes.length) {
    line(`ℹ ${nodes.length - connectableNodes(nodes).length} گره با transport دیگر (XHTTP/gRPC) رد شدند`)
  }

  // آزمودنِ تک‌درخواستی: برای e2e و برای «مطمئن شوم کار می‌کند»
  const testUrl = String(flags.test ?? '').trim()
  if (testUrl) {
    const url = new URL(testUrl)
    const port = Number(url.port) || (url.protocol === 'https:' ? 443 : 80)
    if (url.protocol === 'https:') {
      fail('برای آزمونِ https، خودِ برنامه را روی پورت پروکسی تنظیم کنید (این گزینه http را می‌سنجد)')
    }
    const tunnel = await openTunnel(node, { host: url.hostname, port }, { allowInsecureTls: insecure })
    const request = `GET ${url.pathname}${url.search} HTTP/1.1\r\nHost: ${url.hostname}\r\nUser-Agent: ${'DarliClient/1.0'}\r\nConnection: close\r\n\r\n`
    let received = Buffer.alloc(0)
    tunnel.onData((bytes) => {
      received = Buffer.concat([received, Buffer.from(bytes)])
    })
    let closeReason = ''
    const done = new Promise<void>((resolveDone) =>
      tunnel.onEnd((info) => {
        closeReason = info.reason || (info.code === 1006 ? 'بسته شدن غیرعادی' : `کد ${info.code}`)
        resolveDone()
      })
    )
    tunnel.write(new TextEncoder().encode(request))
    await Promise.race([done, new Promise((r) => setTimeout(r, Number(flags['test-timeout'] ?? 15000)))])
    tunnel.close()
    const statusLine = received.subarray(0, received.indexOf('\r\n') > 0 ? received.indexOf('\r\n') : 40).toString('latin1')
    line(`✓ پاسخ از پشت تونل: ${statusLine || '(خالی)'} — ${received.length} بایت`)
    if (received.length === 0) fail(`تونل باز شد اما بایتی برنگشت${closeReason ? ` — ${closeReason}` : ''}`)
    return
  }

  const socksEndpoint = splitEndpoint(flags.socks, 1080, '127.0.0.1')
  const httpEndpoint = splitEndpoint(flags.http, 18080, '127.0.0.1')
  const resolve = async () => {
    if (!node) throw new Error('گره‌ای انتخاب نشده')
    return node
  }
  const socks: ProxyServer = await startSocks5({ ...socksEndpoint, resolve, onEvent: line })
  const proxy: ProxyServer = await startHttpProxy({ ...httpEndpoint, resolve, onEvent: line })

  line('')
  line(`▶ SOCKS5  ${socks.host}:${socks.port}`)
  line(`▶ HTTP    ${proxy.host}:${proxy.port}`)
  line('  مرورگر/برنامه را روی این پورت‌ها بگذارید؛ ترافیک از گرهٔ پنل رد می‌شود.')
  line('  برای خروج: Ctrl+C')

  // جابه‌جایی خودکار: همان منطقی که در watch است، ولی این‌جا فقط گره عوض می‌شود و
  // کانکشن‌های باز دست‌نخورده می‌مانند (قطع کردنِ دانلود بدتر از تأخیر است).
  const timer = setInterval(async () => {
    if (!panel || manual) return
    try {
      const fresh = await collectUsage(state, { probe: true })
      const nextPick = selectPanel(state, fresh)
      if (!nextPick.name || nextPick.name === panel.name) {
        state = { ...state, usage: fresh }
        return
      }
      const nextPanel = requirePanel(state, nextPick.name)
      const nextNodes = await loadNodes(nextPanel, flags)
      const nextNode = pickNode(nextNodes, flags.node)
      state = markSwitch({ ...state, usage: fresh }, nextPanel.name)
      panel = nextPanel
      nodes = nextNodes
      node = nextNode
      line(`↪ جابه‌جایی خودکار: ${nextPick.reason} → «${panel.name}» / ${describeNode(node)}`)
    } catch (err) {
      line(`⚠ بازبینی سهمیه ناموفق: ${err instanceof Error ? err.message : String(err)}`)
    }
  }, Math.max(30_000, nextCheckMs(panel ? state.usage[panel.name] : undefined)))
  timer.unref?.()

  await new Promise<void>((resolveStop) => {
    const stop = () => {
      clearInterval(timer)
      void socks.close().then(() => proxy.close()).then(() => resolveStop())
    }
    process.once('SIGINT', stop)
    process.once('SIGTERM', stop)
  })
}

async function cmdWatch(flags: Flags): Promise<void> {
  const state0 = loadState()
  if (state0.panels.length === 0) fail('هیچ پنلی ثبت نشده')
  const interval = Math.max(15, Number(flags.interval ?? 60) || 60)
  process.stdout.write(`▶ watch: هر ${interval} ثانیه سهمیه را می‌خواند؛ جابه‌جایی خودکار روشن است\n`)
  for (;;) {
    const state = loadState()
    const usage = await collectUsage(state, { probe: true })
    const picked = selectPanel(state, usage)
    const before = state.current ?? ''
    let next = { ...state, usage }
    if (picked.name && picked.name !== before) {
      next = markSwitch(next, picked.name)
      process.stdout.write(`↪ جابه‌جایی: ${before || '(هیچ)'} → ${picked.name} (${picked.reason})\n`)
    }
    if (picked.allDrained) {
      const wait = Math.min(3600, Math.max(60, ...state.panels.map((p) => usage[p.name]?.secondsToReset ?? 3600)))
      process.stdout.write(`⚠ همهٔ حساب‌ها پر هستند؛ ${formatCountdown(wait)} بعد دوباره می‌کاوم\n`)
    }
    if (flags.out) {
      const panel = requirePanel(next, picked.name)
      try {
        const result = await fetchSubscription(panel, { target: 'base64', timeoutMs: 20000 })
        writeOut(String(flags.out), result.body)
        next = markSwitch(next, panel.name)
      } catch (err) {
        process.stdout.write(`✗ دانلود اشتراک ناموفق: ${err instanceof Error ? err.message : String(err)}\n`)
      }
    }
    saveState(next)
    const wait = nextCheckMs(next.usage[picked.name])
    await new Promise((r) => setTimeout(r, Math.max(interval * 1000, Math.min(wait, 3_600_000))))
  }
}

async function cmdStatus(flags: Flags): Promise<void> {
  const state = loadState()
  const usage = flags['no-probe'] ? state.usage : await collectUsage(state, { probe: true })
  const picked = selectPanel(state, usage)
  const panel = state.panels.find((p) => p.name === picked.name)
  const nodes: NodeInfo[] = []
  if (panel && flags.nodes) {
    try {
      nodes.push(...parseSubscription((await fetchSubscription(panel, { timeoutMs: 20000 })).body))
    } catch {
      /* status must stay readable even if the download fails */
    }
  }
  if (flags.json) {
    process.stdout.write(
      JSON.stringify(
        {
          active: picked.name,
          reason: picked.reason,
          allDrained: picked.allDrained,
          drained: Object.fromEntries(state.panels.map((p) => [p.name, isDrained(usage[p.name])])),
          usage,
          nodes: nodes.length,
          stateFile: statePath(),
        },
        null,
        2
      ) + '\n'
    )
    return
  }
  await cmdList({ ...flags, json: false })
}

export async function main(argv: string[]): Promise<void> {
  const { positional, flags } = parseFlags(argv)
  const command = positional[0] ?? 'help'
  switch (command) {
    case 'add':
      return cmdAdd(flags)
    case 'remove': {
      const state = loadState()
      const name = String(flags.name ?? positional[1] ?? '').trim()
      if (!name) fail('نام پنل را بدهید')
      saveState(removePanel(state, name))
      process.stdout.write(`✓ «${name}» حذف شد\n`)
      return
    }
    case 'list':
      return cmdList(flags)
    case 'status':
      return cmdStatus(flags)
    case 'switch':
      return cmdSwitch(flags)
    case 'refresh':
      return cmdRefresh(flags, positional.slice(1))
    case 'bench':
      return cmdBench(flags)
    case 'watch':
      return cmdWatch(flags)
    case 'connect':
      return cmdConnect(flags)
    case 'help':
    case '--help':
    case '-h':
      process.stdout.write(HELP + '\n')
      return
    default:
      process.stdout.write(HELP + '\n')
      fail(`فرمان ناشناخته: ${command}`)
  }
}

// Only run when invoked directly, so tests can import main() without side effects.
if (process.argv[1] && import.meta.url === `file://${resolve(process.argv[1])}`) {
  main(process.argv.slice(2)).catch((err) => {
    process.stderr.write(`✗ ${err instanceof Error ? err.message : String(err)}\n`)
    process.exitCode = 1
  })
}
