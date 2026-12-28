/**
 * WebSocket خام (RFC 6455) بدون هیچ وابستگی.
 *
 * چرا دستی؟ `WebSocket` سراسری در Node از ۲۲ پایدار شده و در ۲۰.۱۰ (کف نسخهٔ این
 * پکیج) پشت فلگ آزمایشی است. یک کلاینت و یک سرور کوچک همین‌جا می‌نشیند تا
 * `darli connect` روی همان Node 20.10 هم کار کند.
 *
 * چیزهایی که عمداً پیاده نشده: پیامک‌های متنی تکه‌تکهٔ طولانی (> ۱۶ MiB رد می‌شود،
 * چون تونل پروکسی هیچ‌وقت به آن اندازه نمی‌رود و در غیر این صورت یک درخواست مخرب
 * می‌تواند حافظه را بخورد) و `permessage-deflate`.
 */
import crypto from 'node:crypto'
import net from 'node:net'
import tls from 'node:tls'

const HANDSHAKE_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11'

export const OPCODE_CONT = 0x00
export const OPCODE_TEXT = 0x01
export const OPCODE_BINARY = 0x02
export const OPCODE_CLOSE = 0x08
export const OPCODE_PING = 0x09
export const OPCODE_PONG = 0x0a

/** سقف اندازهٔ فریم دریافتی (بایت). بیشتر از این = اتصال را می‌بندیم. */
export const MAX_FRAME_BYTES = 16 * 1024 * 1024

/** `Sec-WebSocket-Accept` درست — همان چیزی که باید به سرور برگردانده شود. */
export function webSocketAccept(key: string): string {
  return crypto.createHash('sha1').update(`${key}${HANDSHAKE_GUID}`).digest('base64')
}

/** مقدار یک هدر از بلاک پاسخ دست‌دادن (بی‌توجه به بزرگ/کوچکی) */
export function headerValue(block: string, name: string): string | null {
  const wanted = name.toLowerCase()
  for (const line of block.split('\r\n').slice(1)) {
    const colon = line.indexOf(':')
    if (colon < 0) continue
    if (line.slice(0, colon).trim().toLowerCase() === wanted) return line.slice(colon + 1).trim()
  }
  return null
}

/** `Sec-WebSocket-Key` تصادفی برای کلاینت */
export function newWebSocketKey(): string {
  return crypto.randomBytes(16).toString('base64')
}

/**
 * یک فریم می‌سازد. فریم‌های سمت کلاینت **باید** ماسک‌شده باشند؛ سرور ماسک نمی‌زند.
 * `maskKey` فقط برای تست‌های قطعی (deterministic) قابل تزریق است.
 */
export function encodeFrame(payload: Uint8Array, opcode = OPCODE_BINARY, mask = true, maskKey?: Uint8Array): Buffer {
  const len = payload.length
  const head: number[] = [0x80 | opcode]
  // ⚠️ بیتِ MASK (0x80 در بایت دوم) باید روشن باشد وگرنه سرور کلید ماسک را
  // «محتوا» می‌گیرد و از همان فریم بعدی کج می‌شود: workerd آن را با
  // «RSV bits set» / «fragmented control frame» می‌بندد.
  const maskBit = mask ? 0x80 : 0
  if (len < 126) head.push(maskBit | len)
  else if (len < 65536) {
    head.push(maskBit | 126, (len >> 8) & 0xff, len & 0xff)
  } else {
    head.push(maskBit | 127)
    for (let i = 7; i >= 0; i--) head.push(Math.floor(len / 2 ** (8 * i)) & 0xff)
  }
  const out = Buffer.allocUnsafe(head.length + (mask ? 4 : 0) + len)
  out.set(head, 0)
  let offset = head.length
  if (mask) {
    const key = maskKey ?? crypto.randomBytes(4)
    out.set(key.subarray(0, 4), offset)
    offset += 4
    for (let i = 0; i < len; i++) out[offset + i] = payload[i]! ^ key[i & 3]!
  } else {
    out.set(payload, offset)
  }
  return out
}

export interface WsFrame {
  fin: boolean
  opcode: number
  payload: Uint8Array
}

/**
 * پارسر افزایشی: بایت خام می‌گیرد، فریم کامل بیرون می‌دهد.
 * اگر داده ناقص باشد نگه می‌دارد؛ اگر چیزی غیرقابل‌تحویل باشد `onError` صدا زده می‌شود.
 */
export function createFrameParser(
  onFrame: (frame: WsFrame) => void,
  onError: (error: Error) => void
): (chunk: Buffer) => void {
  let buffer = Buffer.alloc(0)
  return (chunk) => {
    buffer = buffer.length === 0 ? Buffer.from(chunk) : Buffer.concat([buffer, chunk])
    for (;;) {
      if (buffer.length < 2) return
      const first = buffer[0]!
      const second = buffer[1]!
      const fin = (first & 0x80) !== 0
      const opcode = first & 0x0f
      const masked = (second & 0x80) !== 0
      let length = second & 0x7f
      let offset = 2
      if (length === 126) {
        if (buffer.length < offset + 2) return
        length = (buffer[offset]! << 8) | buffer[offset + 1]!
        offset += 2
      } else if (length === 127) {
        if (buffer.length < offset + 8) return
        length = 0
        for (let i = 0; i < 8; i++) length = length * 256 + buffer[offset + i]!
        offset += 8
      }
      if (length > MAX_FRAME_BYTES) {
        onError(new Error(`frame too large: ${length}`))
        return
      }
      let key: Buffer | null = null
      if (masked) {
        if (buffer.length < offset + 4) return
        key = buffer.subarray(offset, offset + 4)
        offset += 4
      }
      if (buffer.length < offset + length) return
      const payload = new Uint8Array(length)
      for (let i = 0; i < length; i++) {
        const raw = buffer[offset + i]!
        payload[i] = key ? raw ^ key[i & 3]! : raw
      }
      buffer = buffer.subarray(offset + length)
      onFrame({ fin, opcode, payload })
    }
  }
}

export interface WsConnectOptions {
  server: string
  port: number
  path: string
  /** `wss://` — با SNI/Host جدا از آدرس اتصال قابل تنظیم است */
  tls?: boolean
  sni?: string
  headers?: Record<string, string>
  timeoutMs?: number
  /** برای تونل‌هایی که گواهی self-signed دارند (محیط تست/دامنهٔ شخصیِ خراب) */
  rejectUnauthorized?: boolean
}

export type BinarySink = (bytes: Uint8Array) => void

/** چرا بسته شد؟ «closed» بدون دلیل، دقیقاً همان چیزی است که کاربر نمی‌تواند با آن کار کند. */
export interface WsCloseInfo {
  code: number
  reason: string
}

/**
 * اتصال WebSocket باز شده. رویدادها به‌جای Promise هستند چون تونل پروکسی
 * «یک پاسخ» ندارد: تا وقتی زنده است بایت می‌دهد و می‌گیرد.
 */
export class WsConnection {
  private socket: net.Socket | tls.TLSSocket
  private feed: (chunk: Buffer) => void
  private dataHandler: BinarySink | null = null
  private endHandler: ((info: WsCloseInfo) => void) | null = null
  private pending: Uint8Array[] = []
  private pendingOpcode = OPCODE_BINARY
  private closed = false
  private closeInfo: WsCloseInfo = { code: 1006, reason: '' }

  private constructor(socket: net.Socket | tls.TLSSocket, feed: (chunk: Buffer) => void) {
    this.socket = socket
    this.feed = feed
    socket.on('data', (chunk: Buffer) => this.feed(chunk))
    socket.on('close', () => this.handleEnd())
    socket.on('error', () => this.handleEnd({ code: 1006, reason: 'connection reset' }))
  }

  static connect(options: WsConnectOptions): Promise<WsConnection> {
    const key = newWebSocketKey()
    const timeoutMs = options.timeoutMs ?? 12000
    const hostHeader = options.headers?.Host ?? options.sni ?? options.server
    const request = [
      `GET ${options.path || '/'} HTTP/1.1`,
      `Host: ${hostHeader}${options.tls === false && options.port !== 80 ? `:${options.port}` : ''}`,
      'User-Agent: Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
      'Upgrade: websocket',
      'Connection: Upgrade',
      `Sec-WebSocket-Key: ${key}`,
      'Sec-WebSocket-Version: 13',
    ]
    for (const [name, value] of Object.entries(options.headers ?? {})) {
      if (name.toLowerCase() === 'host') continue
      request.push(`${name}: ${value}`)
    }
    const head = Buffer.from(`${request.join('\r\n')}\r\n\r\n`, 'utf8')

    return new Promise<WsConnection>((resolve, reject) => {
      let settled = false
      let buffer = Buffer.alloc(0)
      const netOptions: net.TcpSocketConnectOpts | tls.ConnectionOptions = options.tls
        ? {
            host: options.server,
            port: options.port,
            servername: options.sni || options.server,
            rejectUnauthorized: options.rejectUnauthorized !== false,
            ALPNProtocols: ['http/1.1'],
          }
        : { host: options.server, port: options.port }
      const socket = options.tls ? tls.connect(netOptions as tls.ConnectionOptions) : net.connect(netOptions as net.TcpSocketConnectOpts)
      const timer = setTimeout(() => finish(new Error(`timeout after ${timeoutMs}ms`)), timeoutMs)

      const fail = (error: Error) => {
        socket.destroy()
        finish(error)
      }
      const finish = (error?: Error) => {
        if (settled) return
        settled = true
        clearTimeout(timer)
        socket.removeListener('data', onHead)
        if (error) reject(error)
      }

      const onHead = (chunk: Buffer) => {
        buffer = buffer.length === 0 ? Buffer.from(chunk) : Buffer.concat([buffer, chunk])
        const end = buffer.indexOf('\r\n\r\n')
        if (end < 0) {
          if (buffer.length > 64 * 1024) fail(new Error('handshake response too large'))
          return
        }
        const status = buffer.subarray(0, end).toString('latin1')
        const firstLine = status.split('\r\n', 1)[0] ?? ''
        const code = Number(firstLine.split(' ')[1] ?? '0')
        if (code !== 101) {
          fail(new Error(`websocket upgrade rejected: ${firstLine || 'no response'}`))
          return
        }
        // مقایسهٔ مقدار هدر (نه regex):.accept یک رشتهٔ base64 است که با «=» تمام
        // می‌شود و `\b` بعد از آن سازگار نیست — این باگ یک‌بار دست‌دادن را می‌کشت.
        const accept = headerValue(status, 'sec-websocket-accept')
        if (accept !== webSocketAccept(key)) {
          fail(new Error(accept ? 'websocket accept key mismatch' : 'websocket accept header missing'))
          return
        }
        let frameSink: ((chunk: Buffer) => void) | null = null
        const conn = new WsConnection(socket, (data) => {
          if (frameSink) frameSink(data)
        })
        frameSink = createFrameParser(
          (frame) => conn.handleFrame(frame),
          () => conn.close()
        )
        settled = true
        clearTimeout(timer)
        socket.removeListener('data', onHead)
        // ⚠️ شنوندهٔ دوم اضافه نکنید: سازندهٔ WsConnection همین حالا
        // `(chunk) => feed(chunk)` را روی سوکت گذاشته و `feed` همان `frameSink`
        // است. ثبت یک listener دیگر باعث می‌شد هر chunk دو بار پارس شود و هر
        // پیام **دو بار** به کاربر برسد (در عمل: آکون VLESS و دوباره‌شدنِ بایت‌ها
        // در استریم TCP). نشانه‌اش در تست SOCKS دیده شد، نه با curl.
        const rest = buffer.subarray(end + 4)
        if (rest.length > 0) frameSink(rest)
        resolve(conn)
      }

      socket.on('data', onHead)
      const kick = () => socket.write(head)
      if (options.tls) socket.once('secureConnect', kick)
      else socket.once('connect', kick)
      socket.on('error', (err) => fail(err instanceof Error ? err : new Error(String(err))))
    })
  }

  private handleFrame(frame: WsFrame): void {
    if (frame.opcode === OPCODE_PING) {
      this.socket.write(encodeFrame(frame.payload, OPCODE_PONG))
      return
    }
    if (frame.opcode === OPCODE_PONG) return
    if (frame.opcode === OPCODE_CLOSE) {
      if (frame.payload.length >= 2) {
        this.closeInfo = {
          code: (frame.payload[0]! << 8) | frame.payload[1]!,
          reason: new TextDecoder().decode(frame.payload.subarray(2)),
        }
      }
      this.close()
      return
    }
    if (frame.opcode === OPCODE_CONT) {
      this.pending.push(frame.payload)
      if (!frame.fin) return
      const merged = concat(this.pending)
      this.pending = []
      this.emitData(merged)
      return
    }
    if (!frame.fin) {
      this.pendingOpcode = frame.opcode
      this.pending.push(frame.payload)
      return
    }
    this.emitData(frame.payload)
  }

  private emitData(bytes: Uint8Array): void {
    if (bytes.length === 0) return
    this.dataHandler?.(bytes)
  }

  private handleEnd(info?: WsCloseInfo): void {
    if (this.closed) return
    this.closed = true
    if (info) this.closeInfo = info
    this.endHandler?.(this.closeInfo)
  }

  /** آخرین دلیلِ بسته‌شدن (کد WebSocket + متن سرور) */
  get closeReason(): WsCloseInfo {
    return this.closeInfo
  }

  onData(handler: BinarySink): void {
    this.dataHandler = handler
  }

  onEnd(handler: (info: WsCloseInfo) => void): void {
    this.endHandler = handler
  }

  /** ارسال به‌صورت فریم باینری؛ بدنهٔ بزرگ تکه‌تکه می‌شود (فریم > ۶۴KiB لازم نیست). */
  send(bytes: Uint8Array): void {
    if (this.closed) return
    const CHUNK = 64 * 1024
    for (let i = 0; i < bytes.length; i += CHUNK) {
      this.socket.write(encodeFrame(bytes.subarray(i, i + CHUNK), OPCODE_BINARY))
    }
  }

  close(): void {
    if (this.closed) return
    try {
      this.socket.write(encodeFrame(new Uint8Array([0x03, 0xe8]), OPCODE_CLOSE))
    } catch {
      /* اگر سوکت از قبل رفته، مهم نیست */
    }
    this.closed = true
    this.socket.destroy()
    this.endHandler?.(this.closeInfo)
  }
}

export function concat(parts: Uint8Array[]): Uint8Array {
  let total = 0
  for (const p of parts) total += p.length
  const out = new Uint8Array(total)
  let offset = 0
  for (const p of parts) {
    out.set(p, offset)
    offset += p.length
  }
  return out
}
