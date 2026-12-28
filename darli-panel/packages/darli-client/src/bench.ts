/**
 * Node latency probe: TCP connect + TLS handshake, measured per node.
 *
 * Only what the client can honestly measure from the user's own machine:
 *   - `tcpMs`   — SYN/ACK (reachability of the edge),
 *   - `tlsMs`   — full TLS handshake to the SNI the node actually uses (this is the number that
 *                 correlates with "does the tunnel open fast"),
 *   - `totalMs` — both, which is what a cold connection costs.
 *
 * It does **not** claim to measure throughput: a tunnel's real speed needs payload bytes through
 * the proxy, which requires credentials and would burn the account's quota — the panel's scanner
 * (`cfpilot scan`) is the right tool for that.
 */
import { connect as netConnect, type Socket } from 'node:net'
import { connect as tlsConnect, type TLSSocket } from 'node:tls'
import type { NodeInfo } from './nodes.js'

export interface ProbeResult {
  name: string
  server: string
  port: number
  ok: boolean
  tcpMs: number | null
  tlsMs: number | null
  totalMs: number | null
  error?: string
}

export interface ProbeOptions {
  timeoutMs?: number
  concurrency?: number
  /** TLS is attempted when the node uses tls/reality or is on 443 */
  withTls?: boolean
}

interface TcpOutcome { ms: number; socket?: Socket; error?: string }

function tcpProbe(node: NodeInfo, timeoutMs: number): Promise<TcpOutcome> {
  return new Promise((resolve) => {
    const started = Date.now()
    const socket = netConnect({ host: node.server, port: node.port, noDelay: true })
    let settled = false
    const finish = (value: TcpOutcome) => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      resolve(value)
    }
    const timer = setTimeout(() => {
      socket.destroy()
      finish({ ms: -1, error: 'timeout' })
    }, timeoutMs)
    socket.once('connect', () => finish({ ms: Date.now() - started, socket }))
    socket.once('error', (err) => finish({ ms: -1, error: (err as NodeJS.ErrnoException).code ?? err.message }))
  })
}

function tlsProbe(socket: Socket, node: NodeInfo, timeoutMs: number): Promise<TcpOutcome> {
  return new Promise((resolve) => {
    const started = Date.now()
    const servername = node.sni || node.host || node.server
    let secure: TLSSocket
    let settled = false
    const finish = (value: TcpOutcome) => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      try {
        secure?.destroy()
      } catch {
        /* already gone */
      }
      resolve(value)
    }
    const timer = setTimeout(() => finish({ ms: -1, error: 'tls-timeout' }), timeoutMs)
    try {
      secure = tlsConnect({
        socket,
        servername,
        // Self-signed / reality endpoints legitimately fail strict verification; the client is
        // measuring reachability, not pinning certificates, so rejectUnauthorized stays false.
        rejectUnauthorized: false,
        ALPNProtocols: ['http/1.1'],
      })
    } catch (err) {
      finish({ ms: -1, error: err instanceof Error ? err.message : String(err) })
      return
    }
    secure.once('secure', () => finish({ ms: Date.now() - started }))
    secure.once('error', (err) => finish({ ms: -1, error: (err as NodeJS.ErrnoException).code ?? err.message }))
  })
}

export async function probeNode(node: NodeInfo, opts: ProbeOptions = {}): Promise<ProbeResult> {
  const timeoutMs = opts.timeoutMs ?? 5000
  const base: ProbeResult = { name: node.name, server: node.server, port: node.port, ok: false, tcpMs: null, tlsMs: null, totalMs: null }
  const tcp = await tcpProbe(node, timeoutMs)
  if (tcp.ms < 0) return { ...base, error: tcp.error }
  let tlsMs: number | null = null
  let error: string | undefined
  const wantsTls = opts.withTls !== false && (node.security === 'tls' || node.security === 'reality' || node.port === 443)
  if (wantsTls && tcp.socket) {
    const tls = await tlsProbe(tcp.socket, node, timeoutMs)
    if (tls.ms >= 0) tlsMs = tls.ms
    else error = tls.error
  }
  tcp.socket?.destroy()
  return {
    ...base,
    ok: true,
    tcpMs: tcp.ms,
    tlsMs,
    totalMs: tcp.ms + (tlsMs ?? 0),
    error,
  }
}

/** Run many probes with a concurrency cap (Workers edge IPs are anycast; flooding adds no signal) */
export async function probeNodes(nodes: NodeInfo[], opts: ProbeOptions = {}): Promise<ProbeResult[]> {
  const limit = Math.max(1, Math.min(opts.concurrency ?? 8, 32))
  const out: ProbeResult[] = []
  let cursor = 0
  const worker = async () => {
    while (cursor < nodes.length) {
      const index = cursor++
      out[index] = await probeNode(nodes[index]!, opts)
    }
  }
  await Promise.all(Array.from({ length: Math.min(limit, nodes.length) }, worker))
  return out
}

/** Fastest first; failures keep their error and sort last */
export function rankResults(results: ProbeResult[]): ProbeResult[] {
  return [...results].sort((a, b) => {
    if (a.ok !== b.ok) return a.ok ? -1 : 1
    if (!a.ok) return 0
    return (a.totalMs ?? Number.POSITIVE_INFINITY) - (b.totalMs ?? Number.POSITIVE_INFINITY)
  })
}
