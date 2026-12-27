/**
 * ورودی‌های محلی: SOCKS5 و HTTP/CONNECT.
 *
 * دقیقاً همان چیزی که یک کلاینت مثل v2ray به سیستم‌عامل می‌دهد: یک پورت محلی که
 * هر برنامه‌ای (مرورگر، تلگرام، apt) بدون تغییر کد از آن عبور می‌کند.
 *
 * SOCKS5: نسخهٔ ۵، بدون احراز هویت، فقط `CONNECT` (TCP). `UDP ASSOCIATE`
 * پشتیبانی نمی‌شود — دیتاپلینِ Cloudflare هم UDP روی WS ندارد، پس دروغ گفتن
 * در باندلر بدتر از رد کردن درخواست است.
 *
 * HTTP: `CONNECT` برای HTTPS، و درخواستِ مسیرکامل (`GET http://host/…`) برای HTTP.
 *
 * انتخاب گره برای هر اتصال از `resolve` پرسیده می‌شود، تا وقتی سهمیه تمام شد و
 * پنل عوض شد، کانکشن‌های *جدید* خودکار از پنل بعدی بروند (اتصال‌های باز رها
 * می‌شوند؛ کات‌کردنِ وسطِ دانلود بدتر از تأخیر در جابه‌جایی است).
 */
import net from 'node:net'
import type { Duplex } from 'node:stream'
import http from 'node:http'
import { openTunnel } from './tunnel.js'
import type { Tunnel, TunnelTarget } from './tunnel.js'
import { displayName } from './nodes.js'
import type { NodeInfo } from './nodes.js'

export const SOCKS_OK = 0x00
export const SOCKS_GENERAL_FAILURE = 0x01
export const SOCKS_NOT_ALLOWED = 0x02
export const SOCKS_NETWORK_UNREACHABLE = 0x03
export const SOCKS_HOST_UNREACHABLE = 0x04
export const SOCKS_CONNECTION_REFUSED = 0x05
export const SOCKS_TTL_EXPIRED = 0x06
export const SOCKS_COMMAND_UNSUPPORTED = 0x07
export const SOCKS_ADDRESS_UNSUPPORTED = 0x08

export type NodeResolver = (target: TunnelTarget) => Promise<NodeInfo>

/** شمارندهٔ بایت؛ `up` = از برنامهٔ کاربر به تونل، `down` = از تونل به برنامهٔ کاربر */
export interface TrafficCounters {
  up(bytes: number): void
  down(bytes: number): void
}

export interface ProxyServer {
  close(): Promise<void>
  readonly port: number
  readonly host: string
}

/**
 * پاسخ SOCKS5. دو حالت دارد و اشتباه کردن در آن‌ها اتصال را می‌کشد:
 *
 * • کد موفق (۰x۰۰): باید فقط `write` باشد. `end()` اینجا یعنی «نصفِ اتصال را
 *   بستم» → رویداد close → تونل بلافاصله بسته می‌شود و هیچ داده‌ای رد نمی‌شود.
 * • کد خطا: اتصال معنایی ندارد، پس بعد از نوشتن بسته می‌شود.
 */
function reply(client: net.Socket, code: number, hostBytes = Buffer.alloc(4)): void {
  client.write(Buffer.from([0x05, code, 0x00, 0x01, ...hostBytes, 0x00, 0x00]))
}

function replyAndClose(client: net.Socket, code: number, hostBytes = Buffer.alloc(4)): void {
  client.end(Buffer.from([0x05, code, 0x00, 0x01, ...hostBytes, 0x00, 0x00]))
}


/**
 * پل بین سوکت محلی و تونل.
 *
 * ترتیب اینجا مهم است: داده‌ای که **حین باز شدن تونل** می‌رسد (در عمل: ClientHello
 * که بلافاصله پس از CONNECT می‌آید) اگر listener بعد از `await` وصل شود، گم می‌شود
 * و نتیجه برای کاربر «اتصال بلافاصله قطع می‌شود» است. پس بایت‌ها را اول در صف
 * می‌گذاریم و بعد از باز شدن تونل تخلیه می‌کنیم.
 */
/**
 * تونل را با شمارندهٔ بایت پوشش می‌دهد.
 *
 * چرا اینجا و نه در اپ؟ چون اپ باید عددی نشان دهد که **واقعاً** رد و بدل شده،
 * نه چیزی که برنامهٔ کاربر فرستاده (نیم‌صفحه‌های TCP و بازنشر آکون VLESS این دو
 * را از هم جدا می‌کنند). تونل فقط یک `onData` نگه می‌دارد، پس پوشش دادن همین‌جا
 * تنها جای درست است.
 */
function counted(tunnel: Tunnel, counters?: TrafficCounters): Tunnel {
  if (!counters) return tunnel
  return {
    protocol: tunnel.protocol,
    node: tunnel.node,
    write: (bytes) => {
      counters.up(bytes.length)
      tunnel.write(bytes)
    },
    onData: (handler) =>
      tunnel.onData((bytes) => {
        counters.down(bytes.length)
        handler(bytes)
      }),
    onEnd: (handler) => tunnel.onEnd(handler),
    close: () => tunnel.close(),
  }
}

function bridge(
  socket: Duplex & { end(): void; destroy(): void } & import('node:events').EventEmitter,
  open: () => Promise<Tunnel>,
  fail: (error: unknown) => void,
  counters?: TrafficCounters
): { settle: () => void } {
  let tunnel: Tunnel | null = null
  let settled = false
  const queue: Buffer[] = []
  const onBytes = (chunk: Buffer) => {
    if (tunnel) tunnel.write(new Uint8Array(chunk))
    else if (queue.length < 256) queue.push(chunk)
  }
  socket.on('data', onBytes)
  socket.on('close', () => tunnel?.close())
  socket.on('error', () => tunnel?.close())
  void (async () => {
    try {
      const opened = counted(await open(), counters)
      tunnel = opened
      for (const chunk of queue) opened.write(new Uint8Array(chunk))
      queue.length = 0
      opened.onData((bytes) => socket.write(Buffer.from(bytes)))
      opened.onEnd(() => socket.end())
      settled = true
    } catch (error) {
      fail(error)
      socket.destroy()
    }
  })()
  return {
    settle: () => {
      if (settled && tunnel) tunnel.onData((bytes) => socket.write(Buffer.from(bytes)))
    },
  }
}

type ParsedRequest =
  | { kind: 'ok'; host: string; port: number; size: number }
  | { kind: 'command' }
  | { kind: 'address' }
  | null

/** آدرس/پورت درخواست SOCKS5 را از انتهای هدر می‌خواند */
function readRequestTarget(buffer: Buffer): ParsedRequest {
  if (buffer.length < 5) return null
  const version = buffer[0]!
  const command = buffer[1]!
  const atyp = buffer[3]!
  if (version !== 0x05) return { kind: 'command' }
  if (command !== 0x01) return { kind: 'command' } // UDP ASSOCIATE پشتیبانی نمی‌شود
  let offset = 4
  let host = ''
  if (atyp === 0x01) {
    if (buffer.length < offset + 4) return null
    host = `${buffer[offset]}.${buffer[offset + 1]}.${buffer[offset + 2]}.${buffer[offset + 3]}`
    offset += 4
  } else if (atyp === 0x03) {
    const len = buffer[offset]!
    offset += 1
    if (buffer.length < offset + len + 2) return null
    host = buffer.subarray(offset, offset + len).toString('utf8')
    offset += len
  } else if (atyp === 0x04) {
    if (buffer.length < offset + 16) return null
    const groups: string[] = []
    for (let i = 0; i < 8; i++) groups.push(buffer.readUInt16BE(offset + i * 2).toString(16))
    host = groups.join(':')
    offset += 16
  } else {
    return { kind: 'address' }
  }
  const port = buffer.readUInt16BE(offset)
  return { kind: 'ok', host, port, size: offset + 2 }
}

/**
 * سرور SOCKS5. `greeting` و `request` روی همان سوکت، پشت‌سرهم می‌آیند؛
 * گاهی در یک بسته (Chrome) و گاهی در دو بسته (curl).
 */
export function startSocks5(options: {
  resolve: NodeResolver
  host?: string
  port?: number
  onEvent?: (text: string) => void
  counters?: TrafficCounters
}): Promise<ProxyServer> {
  const host = options.host ?? '127.0.0.1'
  const port = options.port ?? 1080
  const pendingTunnels = new Set<Tunnel>()

  const server = net.createServer((client) => {
    client.on('error', () => client.destroy())
    let stage: 'greeting' | 'request' | 'piped' = 'greeting'
    let buffer = Buffer.alloc(0)
    let tunnel: Tunnel | null = null

    client.on('data', (chunk: Buffer) => {
      if (stage === 'piped') return // پل، داده را خودش به تونل می‌دهد
      buffer = Buffer.concat([buffer, chunk])
      if (stage === 'greeting') {
        if (buffer.length < 2) return
        // هدر تعارف: [VER, NMETHODS, METHOD…] — تعداد متدها بایت **دوم** است.
        // (خواندن آن از بایت اول باعث می‌شد سرور منتظر ۶ بایت بماند و هیچ
        // کلاینتی به مرحلهٔ درخواست نمی‌رسید.)
        const nmethods = buffer[1]!
        if (buffer.length < 2 + nmethods) return
        // فقط «بدون احراز هویت»؛ اگر فرستاد، همان را انتخاب می‌کنیم
        const chosen = buffer.subarray(2, 2 + nmethods).includes(0x00)
        if (!chosen) {
          client.end(Buffer.from([0x05, 0xff]))
          return
        }
        client.write(Buffer.from([0x05, 0x00]))
        buffer = buffer.subarray(2 + nmethods)
        stage = 'request'
      }
      if (stage === 'request') {
        const parsed = readRequestTarget(buffer)
        if (!parsed) return
        if (parsed.kind === 'command') {
          replyAndClose(client, SOCKS_COMMAND_UNSUPPORTED)
          return
        }
        if (parsed.kind === 'address') {
          replyAndClose(client, SOCKS_ADDRESS_UNSUPPORTED)
          return
        }
        buffer = buffer.subarray(parsed.size)
        stage = 'piped'
        void connectAndPipe({ host: parsed.host, port: parsed.port })
      }
    })

    const connectAndPipe = (target: TunnelTarget) => {
      const opened = bridge(
        client,
        async () => {
          const node = await options.resolve(target)
          options.onEvent?.(`→ ${target.host}:${target.port} از «${displayName(node)}»`)
          const openedTunnel = await openTunnel(node, target)
          pendingTunnels.add(openedTunnel)
          // 0.0.0.0:0 در پاسخ موفق مجاز است؛ کلاینت آدرس را از درخواست خودش می‌داند
          reply(client, SOCKS_OK, Buffer.alloc(4))
          return openedTunnel
        },
        (error) => {
          const message = error instanceof Error ? error.message : String(error)
          options.onEvent?.(`✗ ${target.host}:${target.port} — ${message}`)
          replyAndClose(client, /رد کرد|refused/i.test(message) ? SOCKS_HOST_UNREACHABLE : SOCKS_GENERAL_FAILURE)
        },
        options.counters
      )
      void opened
    }
  })

  return new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(port, host, () => {
      resolve({
        port: Number((server.address() as net.AddressInfo).port),
        host,
        close: () =>
          new Promise<void>((done) => {
            for (const t of pendingTunnels) t.close()
            server.close(() => done())
          }),
      })
    })
  })
}

/**
 * پروکسی HTTP: `CONNECT host:port` برای TLS، و درخواست مسیرکامل برای HTTP ساده.
 * روی پورت ۸۰۸۰ می‌نشیند تا با psql/ssh تداخل نکند.
 */
export function startHttpProxy(options: {
  resolve: NodeResolver
  host?: string
  port?: number
  onEvent?: (text: string) => void
  counters?: TrafficCounters
}): Promise<ProxyServer> {
  const host = options.host ?? '127.0.0.1'
  const port = options.port ?? 18080
  const tunnels = new Set<Tunnel>()

  const server = http.createServer((req, res) => {
    const target = httpRequestTarget(req)
    if (!target) {
      res.writeHead(400, { 'content-type': 'text/plain; charset=utf-8' })
      res.end('دارلی: فقط درخواست با مسیر کامل (proxy request) پذیرفته می‌شود')
      return
    }
    void (async () => {
      try {
        const node = await options.resolve(target)
        options.onEvent?.(`→ ${target.host}:${target.port} از «${node.name || node.server}»`)
        const tunnel = await openTunnel(node, target)
        tunnels.add(tunnel)
        const requestUrl = new URL(req.url || '/', 'http://placeholder.invalid')
        const path = `${requestUrl.pathname}${requestUrl.search}`
        const headers = { ...req.headers }
        delete headers.proxyConnection
        delete headers.host
        const head = [`${req.method} ${path} HTTP/1.1`, `Host: ${target.host}`]
        for (const [name, value] of Object.entries(headers)) {
          if (Array.isArray(value)) for (const v of value) head.push(`${name}: ${v}`)
          else if (value) head.push(`${name}: ${value}`)
        }
        tunnel.write(new TextEncoder().encode(`${head.join('\r\n')}\r\n\r\n`))
        req.on('data', (chunk: Buffer) => tunnel.write(new Uint8Array(chunk)))
        req.on('error', () => tunnel.close())
        let headSent = false
        tunnel.onData((bytes) => {
          if (!headSent) {
            headSent = true
            const text = Buffer.from(bytes).toString('latin1')
            const split = text.indexOf('\r\n\r\n')
            const statusLine = text.split('\r\n', 1)[0] ?? ''
            const status = Number(statusLine.split(' ')[1] ?? '502')
            const headerBlock = split >= 0 ? text.slice(0, split) : text
            const outHeaders: Record<string, string | string[]> = {}
            for (const line of headerBlock.split('\r\n').slice(1)) {
              const i = line.indexOf(':')
              if (i < 0) continue
              outHeaders[line.slice(0, i).toLowerCase()] = line.slice(i + 1).trim()
            }
            delete outHeaders['transfer-encoding']
            res.writeHead(Number.isFinite(status) ? status : 502, outHeaders)
            const rest = split >= 0 ? Buffer.from(bytes).subarray(split + 4) : Buffer.alloc(0)
            if (rest.length) res.write(rest)
            return
          }
          res.write(Buffer.from(bytes))
        })
        tunnel.onEnd(() => {
          tunnels.delete(tunnel)
          // اگر حتی هدر پاسخ نیامده، res.end() یک 200 تهی می‌سازد؛ آن را
          // «درگاه بد» کن تا کاربر بفهمد تونل بسته شده، نه اینکه سایت خالی است.
          if (!headSent) res.writeHead(502, { 'content-type': 'text/plain; charset=utf-8' })
          res.end()
        })
        res.on('close', () => tunnel.close())
      } catch (error) {
        options.onEvent?.(`✗ ${target.host}:${target.port} — ${error instanceof Error ? error.message : String(error)}`)
        res.writeHead(502, { 'content-type': 'text/plain; charset=utf-8' })
        res.end('تونل باز نشد')
      }
    })()
  })

  server.on('connect', (req, socket) => {
    const target = connectTarget(req)
    if (!target) {
      socket.end('HTTP/1.1 400 Bad Request\r\n\r\n')
      return
    }
    bridge(
      socket as unknown as net.Socket & Duplex,
      async () => {
        const node = await options.resolve(target)
        options.onEvent?.(`⇄ ${target.host}:${target.port} از «${displayName(node)}»`)
        const tunnel = await openTunnel(node, target)
        tunnels.add(tunnel)
        socket.write('HTTP/1.1 200 Connection Established\r\n\r\n')
        return tunnel
      },
      (error) => {
        options.onEvent?.(`✗ ${target.host}:${target.port} — ${error instanceof Error ? error.message : String(error)}`)
        socket.write('HTTP/1.1 502 Bad Gateway\r\n\r\n')
        socket.end()
      },
      options.counters
    )
  })

  return new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(port, host, () => {
      resolve({
        port: Number((server.address() as net.AddressInfo).port),
        host,
        close: () =>
          new Promise<void>((done) => {
            for (const t of tunnels) t.close()
            server.close(() => done())
          }),
      })
    })
  })
}

function connectTarget(req: http.IncomingMessage): TunnelTarget | null {
  const raw = req.url || ''
  const colon = raw.lastIndexOf(':')
  if (colon < 0) return null
  const host = raw.slice(0, colon)
  const port = Number(raw.slice(colon + 1))
  if (!host || !Number.isFinite(port)) return null
  return { host, port }
}

function httpRequestTarget(req: http.IncomingMessage): TunnelTarget | null {
  if (!req.url || !/^https?:\/\//i.test(req.url)) return null
  try {
    const url = new URL(req.url)
    return { host: url.hostname, port: Number(url.port) || (url.protocol === 'https:' ? 443 : 80) }
  } catch {
    return null
  }
}
