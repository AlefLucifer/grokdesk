/**
 * ساخت «تونل» روی WebSocket: همان سیم‌فرمتی که دیتاپلینِ دارلی انتظار می‌کشد.
 *
 * چیدمان سرصفحه‌ها مستقیماً از `packages/worker-core/src/protocols/{vless,trojan,address}.ts`
 * گرفته شده (و در `test/tunnel.test.ts` با همان بایت‌ها مقابله می‌شود) تا کلاینت و
 * سرور یک چیز را حرف بزنند؛ اگر یک‌روز سرور عوض کند، تست می‌شکند نه کاربر.
 *
 * پشتیبانی‌شده: VLESS + WebSocket، Trojan + WebSocket.
 * پشتیبانی‌نشده (عمداً، فعلاً): XHTTP (نیاز به حالت‌های stream-one/one-cfrb و
 * h2 HAS), gRPC, hysteria2, tuic — این‌ها در خروجی `--test` با پیام فارسی رد می‌شوند.
 */
import crypto from 'node:crypto'
import { WsConnection, concat, type WsCloseInfo } from './ws.js'
import type { NodeInfo } from './nodes.js'

export const COMMAND_TCP = 0x01
export const COMMAND_UDP = 0x02

export interface TunnelTarget {
  host: string
  port: number
}

function isIpv4(value: string): boolean {
  return /^\d{1,3}(\.\d{1,3}){3}$/.test(value) && value.split('.').every((p) => Number(p) <= 255)
}

function isIpv6(value: string): boolean {
  return value.includes(':') && !/^\[?\d+(\.\d+){3}$/.test(value)
}

/** گروه‌های ۱۶تایی IPv6 → ۱۶ بایت (`::` هم می‌فهمد) */
export function ipv6Bytes(address: string): Uint8Array | null {
  const clean = address.replace(/^\[/, '').replace(/\]$/, '').toLowerCase()
  if (!/^[0-9a-f:.]+$/.test(clean) || !clean.includes(':')) return null
  const double = clean.indexOf('::')
  let head: string[]
  let tail: string[]
  if (double >= 0) {
    head = clean.slice(0, double).split(':').filter(Boolean)
    tail = clean.slice(double + 2).split(':').filter(Boolean)
  } else {
    head = clean.split(':')
    tail = []
  }
  // دممای IPv4-_mapped (`::ffff:1.2.3.4`)
  const embedV4 = (list: string[]): string[] => {
    const last = list[list.length - 1]
    if (last && last.includes('.')) {
      const parts = last.split('.').map((p) => Number(p))
      if (parts.length === 4 && parts.every((n) => n >= 0 && n <= 255)) {
        const hi = ((parts[0]! << 8) | parts[1]!).toString(16)
        const lo = ((parts[2]! << 8) | parts[3]!).toString(16)
        return [...list.slice(0, -1), hi, lo]
      }
    }
    return list
  }
  head = embedV4(head)
  tail = embedV4(tail)
  const groups: number[] = []
  const push = (list: string[]): boolean => {
    for (const g of list) {
      if (g.length === 0 || g.length > 4) return false
      const value = Number.parseInt(g, 16)
      if (!Number.isFinite(value)) return false
      groups.push(value)
    }
    return true
  }
  if (!push(head)) return null
  if (double >= 0) {
    const missing = 8 - head.length - tail.length
    if (missing < 0) return null
    for (let i = 0; i < missing; i++) groups.push(0)
    if (!push(tail)) return null
  }
  if (groups.length !== 8) return null
  const out = new Uint8Array(16)
  groups.forEach((g, i) => {
    out[i * 2] = (g >> 8) & 0xff
    out[i * 2 + 1] = g & 0xff
  })
  return out
}

/**
 * «نوع آدرس + آدرس» (بی پورت).
 * در VLESS نوعِ دامنه ۲ و IPv6 نوع ۳ است؛ در Trojan دامنه ۳ و IPv6 نوع ۴
 * (تفاوت تاریخیِ دو پروتکل — اگر اشتباه برود سرور «协议头非法» می‌دهد و بستنِ
 * اتصال تنها نشانه است، پس دقیق همان چیزی که `protocols/address.ts` می‌خواند).
 */
export function encodeAddressBody(host: string, vlessStyle: boolean): Uint8Array {
  if (isIpv4(host)) {
    const parts = host.split('.').map((x) => Number(x))
    return new Uint8Array([1, ...parts])
  }
  if (isIpv6(host)) {
    const bytes = ipv6Bytes(host)
    if (!bytes) return new Uint8Array(0)
    return new Uint8Array([vlessStyle ? 3 : 4, ...bytes])
  }
  const name = new TextEncoder().encode(host)
  if (name.length === 0 || name.length > 255) return new Uint8Array(0)
  return new Uint8Array([vlessStyle ? 2 : 3, name.length, ...name])
}

/** همان بدنه + پورت در انتها — چیدمان Trojan */
export function encodeAddress(host: string, port: number, vlessStyle: boolean): Uint8Array {
  const body = encodeAddressBody(host, vlessStyle)
  if (body.length === 0) return body
  return new Uint8Array([...body, (port >> 8) & 0xff, port & 0xff])
}

export function uuidBytes(uuid: string): Uint8Array | null {
  const clean = uuid.replace(/-/g, '').trim().toLowerCase()
  if (!/^[0-9a-f]{32}$/.test(clean)) return null
  const out = new Uint8Array(16)
  for (let i = 0; i < 16; i++) out[i] = Number.parseInt(clean.slice(i * 2, i * 2 + 2), 16)
  return out
}

/** سرصفحهٔ VLESS: نسخه، UUID، طولِ Addons، فرمان، آدرس */
export function buildVlessHeader(node: { credential: string }, target: TunnelTarget, command = COMMAND_TCP): Buffer {
  const uuid = uuidBytes(node.credential)
  if (!uuid) throw new Error('uuid نامعتبر است')
  // ⚠️ در VLESS پورت **پیش از** آدرس می‌آید (برخلاف Trojan که آدرس بعد از فرمان و
  // پورت در انتهای آدرس است). `parseVless` در worker-core همین را می‌خواند.
  const address = encodeAddressBody(target.host, true)
  if (address.length === 0) throw new Error(`آدرس قابل‌کدگذاری نیست: ${target.host}`)
  return Buffer.concat([
    Buffer.from([0x00]),
    Buffer.from(uuid),
    Buffer.from([0x00]), // Addons خالی: نه flow، نه Mux
    Buffer.from([command]),
    Buffer.from([(target.port >> 8) & 0xff, target.port & 0xff]),
    Buffer.from(address),
  ])
}

export function trojanPasswordHash(password: string): string {
  return crypto.createHash('sha224').update(new TextEncoder().encode(password)).digest('hex')
}

/** سرصفحهٔ Trojan: ۵۶ کاراکتر هش + CRLF + فرمان + آدرس + CRLF */
export function buildTrojanHeader(password: string, target: TunnelTarget, command = COMMAND_TCP): Buffer {
  const address = encodeAddress(target.host, target.port, false)
  if (address.length === 0) throw new Error(`آدرس قابل‌کدگذاری نیست: ${target.host}`)
  return Buffer.concat([
    Buffer.from(`${trojanPasswordHash(password)}\r\n`, 'latin1'),
    Buffer.from([command]),
    Buffer.from(address),
    Buffer.from('\r\n', 'latin1'),
  ])
}

/** سرصفحهٔ پاسخ VLESS (نسخه + وضعیت + طول پیام) — اگر فرستاده نشد `null` */
export function parseVlessStatus(bytes: Uint8Array): { version: number; status: number; message: string } | null {
  if (bytes.length < 2) return null
  const messageLen = bytes[2] ?? 0
  return {
    version: bytes[0]!,
    status: bytes[1]!,
    message: messageLen > 0 && bytes.length >= 3 + messageLen
      ? new TextDecoder().decode(bytes.subarray(3, 3 + messageLen))
      : '',
  }
}

/**
 * خواندن سرصفحه‌ای که یک کلاینت دارلی می‌فرستد (برای سرورِ تست و خودآزمون).
 * `null` یعنی این بایت‌ها سرصفحهٔ معتبر نیستند.
 */
export function parseInboundHeader(bytes: Uint8Array, uuid: string): { command: number; host: string; port: number } | null {
  if (bytes.length < 21 || bytes[0] !== 0x00) return null
  const expected = uuidBytes(uuid)
  if (!expected) return null
  for (let i = 0; i < 16; i++) if (bytes[1 + i] !== expected[i]) return null
  const addonsLen = bytes[17]!
  let offset = 18 + addonsLen
  if (bytes.length < offset + 1) return null
  const command = bytes[offset]!
  offset += 1
  const port = (bytes[offset]! << 8) | bytes[offset + 1]!
  offset += 2
  const atyp = bytes[offset]!
  offset += 1
  let host = ''
  if (atyp === 1) {
    if (bytes.length < offset + 4) return null
    host = Array.from(bytes.subarray(offset, offset + 4)).join('.')
    offset += 4
  } else if (atyp === 2) {
    const len = bytes[offset]!
    offset += 1
    if (bytes.length < offset + len) return null
    host = new TextDecoder().decode(bytes.subarray(offset, offset + len))
    offset += len
  } else if (atyp === 3) {
    if (bytes.length < offset + 16) return null
    const groups: string[] = []
    for (let i = 0; i < 8; i++) groups.push(((bytes[offset + i * 2]! << 8) | bytes[offset + i * 2 + 1]!).toString(16))
    host = groups.join(':')
    offset += 16
  } else {
    return null
  }
  return { command, host, port }
}

export interface OpenTunnelOptions {
  timeoutMs?: number
  /** برای دامنه‌ای که گواهی‌اش self-signed است (محیط تست، یا IP شخصی) */
  allowInsecureTls?: boolean
  onPhase?: (phase: string) => void
}

/**
 * تونل باز شده. رابط عمداً کوچک است: `write` / `onData` / `onEnd` / `close`.
 *
 * چرا خودمان بسته‌بندی می‌کنیم و `WsConnection` را بیرون نمی‌دهیم؟ چون پاسخِ
 * دست‌دادنِ VLESS و اولین بایتِ مقصد می‌تواند در یک فریم WebSocket برسد. اگر
 * مصرف‌کنندهٔ بعدی مستقیم به سوکت وصل شود، آن بایت‌های اضافه دور ریخته می‌شوند
 * (کاربر: «کانکشن نصفه‌نیمه / HTTP 400»). اینجا پیام‌های زودرس در صف می‌مانند.
 */
export interface Tunnel {
  write(bytes: Uint8Array): void
  onData(handler: (bytes: Uint8Array) => void): void
  onEnd(handler: (info: WsCloseInfo) => void): void
  close(): void
  readonly protocol: string
  readonly node: NodeInfo
}

class BufferedTunnel implements Tunnel {
  readonly protocol: string
  private endInfo: WsCloseInfo = { code: 1006, reason: '' }
  private queue: Uint8Array[] = []
  private handler: ((bytes: Uint8Array) => void) | null = null
  private endHandler: ((info: WsCloseInfo) => void) | null = null
  private ended = false

  constructor(readonly connection: WsConnection, readonly node: NodeInfo) {
    this.protocol = node.protocol
    connection.onData((bytes) => {
      if (this.handler) this.handler(bytes)
      else this.queue.push(bytes)
    })
    connection.onEnd((info) => {
      if (this.ended) return
      this.ended = true
      this.endInfo = info
      this.endHandler?.(info)
    })
  }

  /** هرچه در صف مانده را به مصرف‌کنندهٔ جدید می‌دهد (به همان ترتیب رسیدن). */
  onData(handler: (bytes: Uint8Array) => void): void {
    this.handler = handler
    const pending = this.queue
    this.queue = []
    for (const chunk of pending) handler(chunk)
  }

  onEnd(handler: (info: WsCloseInfo) => void): void {
    this.endHandler = handler
    if (this.ended) handler(this.endInfo)
  }

  /** دلیل بسته‌شدن: سرور دارلی اینجا می‌نویسد چرا (UUID اشتباه، سقف سهمیه، SSRF guard…) */
  get closeInfo(): WsCloseInfo {
    return this.endInfo
  }

  write(bytes: Uint8Array): void {
    if (bytes.length > 0) this.connection.send(bytes)
  }

  close(): void {
    this.connection.close()
  }

  /** بایتی که هنگام خواندنِ سرصفحه اضافه آمده را دوباره اول صف می‌گذارد. */
  pushFront(bytes: Uint8Array): void {
    this.queue.unshift(bytes)
  }

  /** فقط پیامِ بعدی را برمی‌دارد (برای خواندن سرصفحهٔ پاسخ). */
  nextMessage(timeoutMs: number): Promise<Uint8Array | null> {
    return new Promise((resolve) => {
      let settled = false
      const finish = (value: Uint8Array | null) => {
        if (settled) return
        settled = true
        clearTimeout(timer)
        restore()
        resolve(value)
      }
      const timer = setTimeout(() => finish(null), timeoutMs)
      const restore = () => {
        // مصرف‌کنندهٔ عادی را دوباره وصل می‌کند
        this.connection.onData((bytes) => {
          if (this.handler) this.handler(bytes)
          else this.queue.push(bytes)
        })
      }
      this.connection.onData((bytes) => finish(bytes))
      const waiting = this.queue.shift()
      if (waiting) finish(waiting)
    })
  }
}

/**
 * اتصال WebSocket به گره باز می‌کند، سرصفحهٔ پروتکل را می‌فرستد و
 * (در VLESS) پاسخ وضعیت را می‌خواند.
 */
export async function openTunnel(
  node: NodeInfo,
  target: TunnelTarget,
  options: OpenTunnelOptions = {}
): Promise<Tunnel> {
  const transport = (node.network || 'ws').toLowerCase()
  if (transport !== 'ws' && transport !== 'websocket') {
    throw new Error(`transport «${node.network || 'نامشخص'}» پشتیبانی نمی‌شود (فعلاً فقط WebSocket)`)
  }
  if (node.protocol === 'shadowsocks' || node.protocol === 'hysteria2' || node.protocol === 'tuic') {
    throw new Error(`پروتکل «${node.protocol}» پشتیبانی نمی‌شود`)
  }
  if (node.protocol !== 'vless' && node.protocol !== 'trojan') {
    throw new Error(`پروتکل «${node.protocol}» شناخته‌شده نیست`)
  }
  const useTls = node.security !== 'none'
  const timeoutMs = options.timeoutMs ?? 12000
  const connection = await WsConnection.connect({
    server: node.server,
    port: node.port,
    path: node.path || '/',
    tls: useTls,
    sni: node.sni || node.host || node.server,
    timeoutMs,
    // گره‌های روی IP بهینه معمولاً SNI دارند ولی Hostِ آدرس؛ بدون این گزینه
    // یک دامنهٔ شخصیِ تازه‌نصب (گواهی Let's Encrypt ناقص) هیچ‌وقت وصل نمی‌شود.
    rejectUnauthorized: !options.allowInsecureTls,
    headers: node.host && node.host !== node.server ? { Host: node.host } : undefined,
  })

  const tunnel = new BufferedTunnel(connection, node)
  const header =
    node.protocol === 'trojan'
      ? buildTrojanHeader(node.credential, target)
      : buildVlessHeader({ credential: node.credential }, target)
  options.onPhase?.(node.protocol === 'trojan' ? 'دست‌دادن trojan' : 'دست‌دادن vless')
  connection.send(header)

  if (node.protocol === 'vless') {
    const message = await tunnel.nextMessage(timeoutMs)
    const status = message ? parseVlessStatus(message) : null
    if (status && status.status !== 0) {
      connection.close()
      throw new Error(`گره رد کرد (وضعیت ${status.status}${status.message ? `: ${status.message}` : ''})`)
    }
    // اگر در همان پیام، بایتی پس از سرصفحهٔ پاسخ آمده، نباید دور ریخته شود:
    // دوباره به صف برمی‌گردانیم تا مصرف‌کنندهٔ بعدی بگیرد.
    if (message) {
      const consumed = 2 + 1 + (message[2] ?? 0)
      if (message.length > consumed) tunnel.pushFront(message.subarray(consumed))
    }
  }
  options.onPhase?.('تونل باز شد')
  return tunnel
}

export { BufferedTunnel }
