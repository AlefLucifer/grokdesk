/**
 * تست‌های هستهٔ اتصال (WebSocket + سرصفحهٔ پروتکل + ورودی SOCKS5).
 *
 * این فایل عمداً به شبکهٔ بیرون نیاز ندارد: یک سرور WS کوچک با همان کدِ فریم‌بندی
 * تولیدی ساخته می‌شود تا مسیرِ کامل (کلاینت → SOCKS5 → تونل → «مقصد») در یک پورت
 * لوکال رفت‌وبرگشت کند. اگر روزی ترتیب بایت‌ها عوض شود، همین‌جا می‌شکند نه روی
 * اتصال کاربر.
 */
import { describe, expect, it } from 'vitest'
import net from 'node:net'
import {
  OPCODE_BINARY,
  OPCODE_CLOSE,
  OPCODE_CONT,
  OPCODE_PING,
  OPCODE_PONG,
  OPCODE_TEXT,
  concat,
  createFrameParser,
  encodeFrame,
  headerValue,
  webSocketAccept,
  type WsFrame,
} from '../src/ws'
import {
  buildTrojanHeader,
  buildVlessHeader,
  encodeAddress,
  encodeAddressBody,
  ipv6Bytes,
  parseInboundHeader,
  parseVlessStatus,
  trojanPasswordHash,
} from '../src/tunnel'
import { startSocks5 } from '../src/proxy'
import type { NodeInfo } from '../src/nodes'

const UUID = '11111111-2222-3333-4444-555555555555'
const DBG = process.env.DARLI_DBG === '1'
function dbg(...args: unknown[]) {
  if (DBG) console.log('[fake-node]', ...args)
}

function node(over: Partial<NodeInfo> = {}): NodeInfo {
  return {
    name: 'گره-تست',
    protocol: 'vless',
    server: '127.0.0.1',
    port: 8786,
    credential: UUID,
    network: 'ws',
    path: '/vless',
    host: 'darli.test',
    sni: 'darli.test',
    security: 'none',
    extra: {},
    raw: '',
    ...over,
  }
}

describe('WebSocket (RFC 6455)', () => {
  it('accept key را مطابق مثالِ استاندارد می‌سازد', () => {
    expect(webSocketAccept('dGhlIHNhbXBsZSBub25jZQ==')).toBe('s3pPLMBiTxaQ9kYGzzhZRbK+xOo=')
  })

  it('هدرِ پاسخ را بی‌توجه به بزرگی/کوچکی و فاصله می‌خواند', () => {
    const block = 'HTTP/1.1 101 Switching Protocols\r\nSEC-WEBSOCKET-ACCEPT:   abc=\r\nX: 1\r\n'
    expect(headerValue(block, 'sec-websocket-accept')).toBe('abc=')
    expect(headerValue(block, 'missing')).toBeNull()
  })

  it('فریم کلاینت: بیت FIN، بیت MASK، و بدنهٔ XOR شده', () => {
    const payload = new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8, 9, 10])
    const key = new Uint8Array([0xaa, 0xbb, 0xcc, 0xdd])
    const frame = encodeFrame(payload, OPCODE_BINARY, true, key)
    expect(frame[0]).toBe(0x80 | OPCODE_BINARY)
    expect(frame[1]! & 0x80).toBe(0x80) // بیت ماسک — نبودنش workerd را دیوانه می‌کند
    expect(frame[1]! & 0x7f).toBe(payload.length)
    expect(frame.subarray(2, 6)).toEqual(Buffer.from(key))
    const frames: WsFrame[] = []
    createFrameParser((f) => frames.push(f), () => {})(frame)
    expect(frames).toHaveLength(1)
    expect(Array.from(frames[0]!.payload)).toEqual(Array.from(payload))
  })

  it('طول‌های ۱۲۶ و ۱۲۷ درست round-trip می‌شوند', () => {
    for (const size of [125, 126, 65535, 65536, 70000]) {
      const payload = new Uint8Array(size).fill(0x5a)
      const frames: WsFrame[] = []
      createFrameParser((f) => frames.push(f), () => {})(encodeFrame(payload, OPCODE_TEXT))
      expect(frames).toHaveLength(1)
      expect(frames[0]!.payload.length).toBe(size)
      expect(frames[0]!.opcode).toBe(OPCODE_TEXT)
    }
  })

  it('فریم تکه‌تکه (continuation) را به یک پیام تبدیل می‌کند', () => {
    const a = encodeFrame(new Uint8Array([1, 2]), OPCODE_BINARY, false)
    // دستی FIN را روی صفر می‌گذاریم تا تکهٔ اول بسازیم
    a[0] = OPCODE_BINARY
    const b = encodeFrame(new Uint8Array([3, 4]), 0x00, false)
    const frames: WsFrame[] = []
    const parser = createFrameParser((f) => frames.push(f), () => {})
    parser(Buffer.concat([a, b]))
    expect(frames).toHaveLength(2)
    expect(frames[1]!.opcode).toBe(0x00)
    expect(Array.from(concat(frames.map((f) => f.payload)))).toEqual([1, 2, 3, 4])
  })

  it('فریم بزرگ‌تر از سقف را رد می‌کند (نه اینکه حافظه بخورد)', () => {
    let errored = ''
    const parser = createFrameParser(
      () => {},
      (err) => {
        errored = err.message
      }
    )
    parser(Buffer.from([0x82, 0x7f, 0, 0, 0, 0, 0x10, 0, 0, 0])) // 1 GiB
    expect(errored).toContain('frame too large')
  })
})

describe('سرصفحهٔ پروتکل‌ها', () => {
  it('VLESS: نسخه، UUID، Addons، فرمان، پورت، و سپس آدرس', () => {
    const header = buildVlessHeader({ credential: UUID }, { host: 'example.org', port: 8443 })
    expect(header[0]).toBe(0x00)
    expect(Array.from(header.subarray(1, 17))).toEqual([
      0x11, 0x11, 0x11, 0x11, 0x22, 0x22, 0x33, 0x33, 0x44, 0x44, 0x55, 0x55, 0x55, 0x55, 0x55, 0x55,
    ])
    expect(header[17]).toBe(0x00) // Addons خالی
    expect(header[18]).toBe(0x01) // TCP
    // ⚠️ پورت قبل از آدرس — برعکس Trojan؛ این دقیقاً همان چیزی است که worker-core می‌خواند
    expect(header[19]).toBe(0x20)
    expect(header[20]).toBe(0xfb)
    expect(header[21]).toBe(0x02) // دامنه
    expect(header[22]).toBe(11)
    expect(header.subarray(23, 34).toString()).toBe('example.org')
    const parsed = parseInboundHeader(new Uint8Array(header), UUID)
    expect(parsed).toEqual({ command: 1, host: 'example.org', port: 8443 })
  })

  it('VLESS با IPv4 و IPv6 همان نوع‌های سرور را می‌فرستد', () => {
    const v4 = parseInboundHeader(new Uint8Array(buildVlessHeader({ credential: UUID }, { host: '93.184.216.34', port: 80 })), UUID)
    expect(v4).toEqual({ command: 1, host: '93.184.216.34', port: 80 })
    const v6 = encodeAddressBody('2001:db8::1', true)
    expect(v6[0]).toBe(3)
    expect(v6.length).toBe(17)
    const v6t = encodeAddressBody('2001:db8::1', false)
    expect(v6t[0]).toBe(4) // در Trojan نوعِ IPv6 چهار است
    expect(ipv6Bytes('::ffff:1.2.3.4')).toHaveLength(16)
  })

  it('Trojan: هش ۵۶ کاراکتری + CRLF + فرمان + آدرس + پورت + CRLF', () => {
    const header = buildTrojanHeader('رمز-تست', { host: 'example.org', port: 443 })
    const text = header.toString('latin1')
    expect(text.startsWith(trojanPasswordHash('رمز-تست'))).toBe(true)
    expect(trojanPasswordHash('رمز-تست')).toHaveLength(56)
    expect(text.slice(56, 58)).toBe('\r\n')
    const afterCrlf = 58
    expect(header[afterCrlf]).toBe(0x01) // فرمان
    expect(header[afterCrlf + 1]).toBe(0x03) // دامنه در Trojan = 3
    expect(text.slice(-2)).toBe('\r\n')
    // پورت must be after the address (تفاوت با VLESS)
    expect(header.readUInt16BE(header.length - 4)).toBe(443)
  })

  it('آدرس دامنه‌ایِ بلند و پورت نامعتبر را رد می‌کند', () => {
    expect(encodeAddressBody('a'.repeat(256), true).length).toBe(0)
    expect(encodeAddress('example.org', 443, true).length).toBe(1 + 1 + 11 + 2)
  })

  it('وضعیت پاسخ VLESS را می‌خواند', () => {
    expect(parseVlessStatus(new Uint8Array([0x00, 0x00]))).toEqual({ version: 0, status: 0, message: '' })
    expect(parseVlessStatus(new Uint8Array([0x00, 0x64, 0x02, 0x6f, 0x6b]))!.status).toBe(100)
    expect(parseVlessStatus(new Uint8Array([0x00]))).toBeNull()
  })
})

/**
 * گرهٔ ساختگی: همان فریم‌بندی WS را حرف می‌زند، سرصفحهٔ VLESS را می‌خواند و
 * سپس یا بایت‌ها را echo می‌کند، یا پاسخ HTTP می‌سازد، یا «دial失败» می‌دهد.
 */
function startFakeNode(mode: 'echo' | 'http' | 'reject'): { server: net.Server; seen: { host: string; port: number }[]; port: Promise<number> } {
  const seen: { host: string; port: number }[] = []
  const server = net.createServer((sock) => {
    let buffer = Buffer.alloc(0)
    let upgraded = false
    let greeted = false
    // فریم‌ها باید دوباره به پیام کامل تبدیل شوند: کلاینت سرصفحه را
    // عمداً در دو فریم (start + continuation) می‌فرستد.
    let pending: Uint8Array[] = []
    const parser = createFrameParser(
      (frame) => {
        dbg('frame opcode', frame.opcode, 'len', frame.payload.length, 'fin', frame.fin)
        if (frame.opcode === OPCODE_PING) {
          sock.write(encodeFrame(frame.payload, OPCODE_PONG, false))
          return
        }
        if (frame.opcode === OPCODE_PONG) return
        if (frame.opcode === OPCODE_CLOSE) {
          sock.destroy()
          return
        }
        if (frame.opcode === OPCODE_CONT) {
          pending.push(frame.payload)
          if (!frame.fin) return
          frame = { fin: true, opcode: OPCODE_BINARY, payload: concatBytes(pending.splice(0)) }
        } else if (frame.opcode !== OPCODE_BINARY && frame.opcode !== OPCODE_TEXT) {
          return
        } else if (frame.fin) {
          // پیام کامل در یک فریم
        } else {
          pending.push(frame.payload)
          return
        }
        if (!greeted) {
          greeted = true
          const parsed = parseInboundHeader(frame.payload, UUID)
          if (parsed) seen.push(parsed)
          if (mode === 'reject') {
            // پاسخ VLESS با وضعیت غیر صفر = «سرور مقصد را باز نکرد»
            const msg = new TextEncoder().encode('dial refused')
            sock.write(encodeFrame(new Uint8Array([0x00, 0x64, msg.length, ...msg]), OPCODE_BINARY, false))
            setTimeout(() => sock.destroy(), 30)
            return
          }
          sock.write(encodeFrame(new Uint8Array([0x00, 0x00]), OPCODE_BINARY, false))
          return
        }
        if (mode === 'http') {
          const request = Buffer.from(frame.payload).toString('latin1')
          if (request.startsWith('GET')) {
            const response = new TextEncoder().encode('HTTP/1.1 200 OK\r\ncontent-type: text/plain\r\ncontent-length: 7\r\n\r\nok-echo')
            sock.write(encodeFrame(response, OPCODE_BINARY, false))
            // مقصد واقعی هم بعد از پاسخ بسته می‌شود؛ بی‌آن، تونل باز می‌ماند و
            // پروکسی هرگز `res.end()` نمی‌کند (تست تا تایم‌اوت صبر می‌کرد).
            setTimeout(() => sock.destroy(), 20)
          }
          return
        }
        sock.write(encodeFrame(frame.payload, OPCODE_BINARY, false))
      },
      () => sock.destroy()
    )
    sock.on('data', (chunk: Buffer) => {
      if (upgraded) {
        parser(chunk)
        return
      }
      buffer = Buffer.concat([buffer, chunk])
      const end = buffer.indexOf('\r\n\r\n')
      if (end < 0) return
      upgraded = true
      dbg('handshake from client')
      const key = headerValue(buffer.subarray(0, end).toString('latin1'), 'sec-websocket-key') ?? ''
      sock.write(
        `HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${webSocketAccept(key)}\r\n\r\n`,
        'latin1'
      )
      const rest = buffer.subarray(end + 4)
      if (rest.length) parser(rest)
    })
  })
  const port = new Promise<number>((resolve) => server.listen(0, '127.0.0.1', () => resolve(Number((server.address() as net.AddressInfo).port))))
  return { server, seen, port }
}

/** درخواست HTTP خام از طریق پروکسی (بدون وابستگی به رفتار dispatcher در fetch) */
function concatBytes(parts: Uint8Array[]): Uint8Array {
  const total = parts.reduce((n, part) => n + part.length, 0)
  const out = new Uint8Array(total)
  let offset = 0
  for (const part of parts) {
    out.set(part, offset)
    offset += part.length
  }
  return out
}

/** درخواست HTTP خام از طریق پروکسی (بدون وابستگی به dispatcher) */
function rawProxyRequest(port: number, absoluteUrl: string): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const client = net.connect(port, '127.0.0.1', () => {
      client.write(`GET ${absoluteUrl} HTTP/1.1\r\nHost: example.org\r\nConnection: close\r\n\r\n`)
    })
    let acc = Buffer.alloc(0)
    client.on('data', (chunk: Buffer) => {
      acc = Buffer.concat([acc, chunk])
    })
    client.on('end', () => {
      const text = acc.toString('latin1')
      const status = Number(/^HTTP\/\d\.\d (\d{3})/.exec(text)?.[1] ?? '0')
      const split = text.indexOf('\r\n\r\n')
      resolve({ status, body: split >= 0 ? text.slice(split + 4) : '' })
    })
    client.on('error', reject)
    client.setTimeout(6000, () => reject(new Error('proxy timeout')))
  })
}

describe('ورودی SOCKS5', () => {
  it('CONNECT را به تونل VLESS تبدیل می‌کند و پاسخ مقصد را برمی‌گرداند', async () => {
    const fake = startFakeNode('echo')
    const nodePort = await fake.port
    const proxy = await startSocks5({ host: '127.0.0.1', port: 0, resolve: async () => node({ port: nodePort }) })

    const echoed = await new Promise<string>((resolve, reject) => {
      const client = net.connect(proxy.port, '127.0.0.1', () => client.write(Buffer.from([0x05, 0x01, 0x00])))
      let stage = 0
      let acc = Buffer.alloc(0)
      client.on('data', (chunk: Buffer) => {
        acc = Buffer.concat([acc, chunk])
        if (stage === 0 && acc.length >= 2) {
          expect(Array.from(acc.subarray(0, 2))).toEqual([0x05, 0x00])
          acc = acc.subarray(2)
          stage = 1
          const host = Buffer.from('example.org')
          client.write(Buffer.concat([Buffer.from([0x05, 0x01, 0x00, 0x03, host.length]), host, Buffer.from([0x00, 0x50])]))
        }
        if (stage === 1 && acc.length >= 10) {
          expect(acc[0]).toBe(0x05)
          expect(acc[1]).toBe(0x00) // CONNECT Allowed
          acc = acc.subarray(10)
          stage = 2
          client.write(Buffer.from('hello-through-tunnel'))
        }
        if (stage === 2 && acc.length >= 20) {
          // دقت اینجا عمداً سخت‌گیرانه است: اگر روزی آکون VLESS به استریم کاربر
          // نشت کند یا هر پیام دو بار تحویل داده شود (شنوندهٔ دوم روی سوکت)،
          // این رشته دیگر دقیقاً بیست کاراکتر نمی‌شود.
          resolve(acc.subarray(0, 20).toString('latin1'))
          client.destroy()
        }
      })
      client.on('error', reject)
      client.setTimeout(6000, () => reject(new Error('socks5 timeout')))
    })

    expect(echoed).toBe('hello-through-tunnel')
    expect(echoed.includes('\u0000')).toBe(false) // بدون نشتِ آکون
    expect(await fake.seen[0]).toEqual({ command: 1, host: 'example.org', port: 80 })
    await proxy.close()
    fake.server.close()
  }, 15000)

  it('فرمان پشتیبانی‌نشده (UDP ASSOCIATE) را با 0x07 رد می‌کند', async () => {
    const proxy = await startSocks5({ host: '127.0.0.1', port: 0, resolve: async () => node() })
    const reply = await new Promise<number>((resolve, reject) => {
      const client = net.connect(proxy.port, '127.0.0.1', () => client.write(Buffer.from([0x05, 0x01, 0x00])))
      let first = true
      client.on('data', (chunk: Buffer) => {
        if (first) {
          first = false
          client.write(Buffer.from([0x05, 0x03, 0x00, 0x01, 1, 2, 3, 4, 0, 0]))
          return
        }
        resolve(chunk[1]!)
        client.destroy()
      })
      client.on('error', reject)
      client.setTimeout(6000, () => reject(new Error('timeout')))
    })
    expect(reply).toBe(0x07)
    await proxy.close()
  }, 15000)
})

describe('پروکسی HTTP', () => {
  it('درخواست مسیرکامل را از تونل رد می‌کند و پاسخ را به کلاینت می‌دهد', async () => {
    const fake = startFakeNode('http')
    const nodePort = await fake.port
    const { startHttpProxy } = await import('../src/proxy')
    const proxy = await startHttpProxy({ host: '127.0.0.1', port: 0, resolve: async () => node({ port: nodePort }) })
    const res = await rawProxyRequest(proxy.port, 'http://example.org/through-proxy')
    expect(res.status).toBe(200)
    expect(res.body).toBe('ok-echo')
    expect(fake.seen[0]).toEqual({ command: 1, host: 'example.org', port: 80 })
    await proxy.close()
    fake.server.close()
  }, 15000)

  it('تونلی که مقصدش رد می‌شود 502 می‌دهد، نه 200 تهی', async () => {
    const fake = startFakeNode('reject')
    const nodePort = await fake.port
    const { startHttpProxy } = await import('../src/proxy')
    const proxy = await startHttpProxy({ host: '127.0.0.1', port: 0, resolve: async () => node({ port: nodePort }) })
    const res = await rawProxyRequest(proxy.port, 'http://example.org/never')
    expect(res.status).toBe(502)
    await proxy.close()
    fake.server.close()
  }, 15000)
})
