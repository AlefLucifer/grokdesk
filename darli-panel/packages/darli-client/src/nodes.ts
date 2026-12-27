/**
 * Subscription → node model.
 *
 * The panel emits four payload shapes from one endpoint (`base64` link list, plain links,
 * Clash YAML, sing-box JSON). The client only needs name + endpoint + transport, so links are
 * parsed properly and the two config formats are parsed shallowly — enough to list and measure
 * nodes, not enough to be a second renderer. Unknown lines are skipped, never fatal: a malformed
 * entry in a 300-node subscription must not hide the other 299.
 */

export interface NodeInfo {
  /** Display name from the subscription (`#标签`) */
  name: string
  protocol: 'vless' | 'trojan' | 'shadowsocks' | 'hysteria2' | 'tuic' | 'unknown'
  server: string
  port: number
  /** UUID / password / method-secret, whatever the protocol calls it */
  credential: string
  network: string
  /** WebSocket path / gRPC service name / XHTTP path */
  path: string
  host: string
  sni: string
  security: string
  /** Reality / ECH / uTLS extras, passed through so a future panel node type still round-trips */
  extra: Record<string, string>
  /** Raw link, so `refresh --keep-raw` can hand the node to a real kernel unchanged */
  raw: string
}

const LINK = /^(vless|trojan|ss|hysteria2|tuic):\/\//i

/** `host:port` from an authority, with IPv6 brackets handled */
function splitAuthority(authority: string): { server: string; port: number } {
  const at = authority.lastIndexOf('@')
  const hostPort = at >= 0 ? authority.slice(at + 1) : authority
  if (hostPort.startsWith('[')) {
    const close = hostPort.indexOf(']')
    const server = hostPort.slice(1, close)
    const port = Number(hostPort.slice(close + 1).replace(/^:/, ''))
    return { server, port: Number.isFinite(port) ? port : 443 }
  }
  const colon = hostPort.lastIndexOf(':')
  if (colon < 0) return { server: hostPort, port: 443 }
  const port = Number(hostPort.slice(colon + 1))
  return { server: hostPort.slice(0, colon), port: Number.isFinite(port) ? port : 443 }
}

function decodeParam(value: string): string {
  try {
    return decodeURIComponent(value)
  } catch {
    return value
  }
}

function parseQuery(search: string): Record<string, string> {
  const out: Record<string, string> = {}
  for (const pair of search.split('&')) {
    if (!pair) continue
    const eq = pair.indexOf('=')
    if (eq < 0) out[decodeParam(pair)] = ''
    else out[decodeParam(pair.slice(0, eq))] = decodeParam(pair.slice(eq + 1))
  }
  return out
}

/** Parse one `vless://…` / `trojan://…` link; returns null when it is not usable */
export function parseLink(line: string): NodeInfo | null {
  const text = line.trim()
  if (!LINK.test(text)) return null
  const hash = text.indexOf('#')
  const body = hash >= 0 ? text.slice(0, hash) : text
  const name = hash >= 0 ? decodeParam(text.slice(hash + 1)) : ''
  const qmark = body.indexOf('?')
  const head = qmark >= 0 ? body.slice(0, qmark) : body
  const query = qmark >= 0 ? parseQuery(body.slice(qmark + 1)) : {}
  const scheme = (head.match(/^([a-z0-9]+):\/\//i)?.[1] ?? '').toLowerCase()
  // آخرین @ مرز اعتبارنامه است: رمزهای trojan می‌توانند خودشان @ داشته باشند
  const credEnd = head.lastIndexOf('@')
  if (credEnd < 0) return null
  const credential = decodeURIComponent(head.slice(head.indexOf('://') + 3, credEnd))
  const { server, port } = splitAuthority(head.slice(credEnd + 1))
  if (!server || !port) return null

  const protocol: NodeInfo['protocol'] =
    scheme === 'vless' || scheme === 'trojan' || scheme === 'ss'
      ? scheme === 'ss'
        ? 'shadowsocks'
        : (scheme as 'vless' | 'trojan')
      : scheme === 'hysteria2' || scheme === 'tuic'
        ? scheme
        : 'unknown'

  const extra: Record<string, string> = {}
  for (const key of ['pbk', 'sid', 'spx', 'fp', 'insecure', 'ECH', 'ALPN', 'alpn', 'mode', 'serviceName']) {
    if (query[key]) extra[key.toLowerCase()] = query[key]
  }

  return {
    name: name || `${protocol}:${server}`,
    protocol,
    server,
    port,
    credential,
    network: query.type ?? (query['host'] ? 'ws' : ''),
    path: query.path ?? query.serviceName ?? '',
    host: query.host ?? '',
    sni: query.sni ?? query.peer ?? '',
    security: query.security ?? (query.pbk ? 'reality' : query.tls === '1' || query.security === 'tls' ? 'tls' : ''),
    extra,
    raw: text,
  }
}

/** Base64 link list, plain link list, or one link per line — the panel emits all three */
export function decodeSubscription(payload: string): string {
  const compact = payload.replace(/\s+/g, '')
  if (!compact || compact.length % 4 === 0 && /^[A-Za-z0-9+/=]+$/.test(compact)) {
    try {
      const decoded = Buffer.from(compact, 'base64').toString('utf8')
      // Only accept the decode when it actually produced links
      if (LINK.test(decoded)) return decoded
    } catch {
      /* not base64 — fall through */
    }
  }
  return payload
}

/** Parse a whole subscription body into nodes */
export function parseSubscription(payload: string): NodeInfo[] {
  const text = decodeSubscription(payload)
  if (/^\s*proxies\s*:/m.test(text) || /^\s*outbounds\s*:/m.test(text)) {
    return parseConfigFormat(text)
  }
  const out: NodeInfo[] = []
  const seen = new Set<string>()
  for (const line of text.split(/\r?\n/)) {
    const node = parseLink(line)
    if (!node) continue
    const id = `${node.protocol}://${node.credential}@${node.server}:${node.port}`
    if (seen.has(id)) continue
    seen.add(id)
    out.push(node)
  }
  return out
}

/**
 * Shallow reader for Clash `proxies:` / sing-box `outbounds:` blocks.
 *
 * Line-oriented on purpose: a full YAML parser would be a dependency, and the client only needs
 * (name, server, port, network, path) to list and measure. Anything it cannot read stays blank.
 */
function parseConfigFormat(text: string): NodeInfo[] {
  const out: NodeInfo[] = []
  let current: Partial<NodeInfo> & { extra?: Record<string, string> } | null = null
  const flush = () => {
    if (current?.name && current.server && current.port) {
      out.push({
        name: current.name,
        protocol: (current.protocol ?? 'unknown') as NodeInfo['protocol'],
        server: current.server,
        port: current.port,
        credential: current.credential ?? '',
        network: current.network ?? '',
        path: current.path ?? '',
        host: current.host ?? '',
        sni: current.sni ?? '',
        security: current.security ?? '',
        extra: current.extra ?? {},
        raw: '',
      })
    }
    current = null
  }
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim()
    if (line.startsWith('- name:') || line.startsWith('- uuid:') || line.startsWith('{"outbounds"')) {
      flush()
      const value = line.slice(line.indexOf(':') + 1).trim().replace(/^["']|["']$/g, '')
      current = { name: value, extra: {} }
      continue
    }
    if (!current) continue
    const kv = line.match(/^([A-Za-z0-9_-]+):\s*(.*)$/)
    if (!kv) continue
    const key = kv[1]!.toLowerCase()
    const value = kv[2]!.trim().replace(/^["']|["']$/g, '')
    if (key === 'server') current.server = value
    else if (key === 'port') current.port = Number(value) || 443
    // دو کلید جدا: `type` پروتکل است (vless/trojan/ss) و `network` انتقال (ws/grpc/xhttp).
    // در sing-box هم `type` همان نقش پروتکل را دارد، پس یک مسیر هر دو را می‌خواند.
    else if (key === 'type') {
      if (value === 'vless' || value === 'trojan') current.protocol = value
      else if (value === 'shadowsocks' || value === 'ss') current.protocol = 'shadowsocks'
      else if (value === 'hysteria2' || value === 'tuic') current.protocol = value
      else if (!current.network) current.network = value
    } else if (key === 'network') current.network = value
    else if (key === 'uuid' || key === 'password') current.credential = value
    else if (key === 'servername' || key === 'sni') current.sni = value
    else if (key === 'host-header' || key === 'host') current.host = value
    else if (key === 'path') current.path = value
    else if (key === 'tls' || key === 'security') current.security = value
  }
  flush()
  return out
}

/** Human label for the CLI table */
export function describeNode(node: NodeInfo): string {
  const transport = node.network || 'tcp'
  const security = node.security === 'reality' ? '+reality' : node.security === 'tls' ? '+tls' : ''
  return `${node.protocol}/${transport}${security}:${node.port}`
}
