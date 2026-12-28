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
/**
 * برچسب فارسی گره.
 *
 * نام گره‌ها از اشتراکِ بالادست می‌آید و اغلب چینی است. کاربر نباید کاراکتر
 * چینی در رابط ببیند، پس واژه‌های رایج برگردانده می‌شوند و هر چیزی که می‌ماند
 * حذف می‌شود؛ نام خام برای عیب‌یابی اپراتور در `node.rawName` دست‌نخورده است.
 */
const FA_TOKENS: [RegExp, string][] = [
  [/官方|官/g, 'رسمی'],
  [/优选|首選/g, 'برگزیده'],
  [/高速|快速/g, 'پرشتاب'],
  [/低延迟|延遲/g, 'کم‌تأخیر'],
  [/剩余|剩餘/g, 'باقی‌مانده'],
  [/流量/g, 'حجم'],
  [/解锁|解鎖/g, 'آنلاک'],
  [/原生/g, 'اصلی'],
  [/中转|中轉/g, 'میانجی'],
  [/入口/g, 'ورودی'],
  [/节点|節點/g, 'گره'],
  [/线路|線路/g, 'خط'],
  [/宽带|寬帶/g, 'پهن‌باند'],
  [/测试|測試/g, 'آزمایش'],
  [/到期/g, 'مهلت'],
  [/当前|目前/g, 'فعلی'],
  [/已用/g, 'مصرفی'],
  [/总量|總量/g, 'کل'],
  [/折扣/g, 'تخفیف'],
  [/双倍/g, 'دوبرابر'],
  [/公益/g, 'عمومی'],
  [/付费|付費/g, 'ویژه'],
  [/体验|體驗/g, 'نمونه'],
  [/月/g, '/'],
  [/日/g, '.'],
  [/年/g, '/'],
]

/**
 * شهر و کشور → فارسی.
 *
 * کاربر ایرانی گره را با اسم شهر انتخاب می‌کند («پایتخت هلند» یا «آمستردام»)،
 * پس اگر فقط ترجمهٔ واژگانِ عمومی را بیاوریم، بیشتر گره‌ها بی‌نام می‌مانند.
 * ترتیب مهم است: عبارت‌های بلندتر باید اول بیایند (tokyo قبل از توکیو نه برعکس).
 */
const FA_PLACES: [RegExp, string][] = [
  [/洛杉矶|洛杉磯/g, 'لس‌آنجلس'],
  [/圣何塞|聖荷西/g, 'سن‌خوزه'],
  [/硅谷|矽谷/g, 'سیلیکون‌ولی'],
  [/纽约|紐約/g, 'نیویورک'],
  [/芝加哥/g, 'شیکاگو'],
  [/达拉斯/g, 'دالاس'],
  [/阿什本|阿什本/g, 'آشبرن'],
  [/迈阿密/g, 'مایامی'],
  [/西雅图|西雅圖/g, 'سیاتل'],
  [/多伦多|多倫多/g, 'تورنتو'],
  [/温哥华|溫哥華/g, 'ونکوور'],
  [/蒙特利尔|蒙特婁/g, 'مونترال'],
  [/墨西哥城/g, 'مکزیکو سیتی'],
  [/圣保罗|聖保羅/g, 'سائوپائولو'],
  [/伦敦|倫敦/g, 'لندن'],
  [/都柏林/g, 'دوبلین'],
  [/巴黎/g, 'پاریس'],
  [/法兰克福|法蘭克福/g, 'فرانکفورت'],
  [/阿姆斯特丹/g, 'آمستردام'],
  [/柏林/g, 'برلین'],
  [/慕尼黑/g, 'مونیخ'],
  [/马德里|馬德里/g, 'مادرید'],
  [/巴塞罗那|巴塞羅那/g, 'بارسلون'],
  [/米兰|米蘭/g, 'میلان'],
  [/罗马|羅馬/g, 'رم'],
  [/维也纳|維也納/g, 'وین'],
  [/华沙|華沙/g, 'ورشو'],
  [/布达佩斯/g, 'بوداپست'],
  [/斯德哥尔摩|斯德哥爾摩/g, 'استکهلم'],
  [/奥斯陆|奥斯陸/g, 'اسلو'],
  [/赫尔辛基/g, 'هلسینکی'],
  [/哥本哈根/g, 'کپنهاگ'],
  [/布鲁塞尔|布魯塞爾/g, 'بروکسل'],
  [/里斯本/g, 'لیسبون'],
  [/伊斯坦布尔|伊斯坦堡/g, 'استانبول'],
  [/莫斯科/g, 'مسکو'],
  [/圣彼得堡/g, 'سن‌پترسبورگ'],
  [/基辅|基輔/g, 'کی‌یف'],
  [/德黑兰|德黑蘭/g, 'تهران'],
  [/迪拜/g, 'دبی'],
  [/利雅得/g, 'ریاض'],
  [/特拉维夫/g, 'تل‌آویو'],
  [/孟买|孟買/g, 'بمبئی'],
  [/新德里/g, 'دهلی نو'],
  [/卡拉奇/g, 'کراچی'],
  [/达卡/g, 'داکا'],
  [/斯里兰卡/g, 'سری‌لانکا'],
  [/阿拉木图|阿拉木圖/g, 'آلماتی'],
  [/塔什干/g, 'تاشکند'],
  [/新加坡/g, 'سنگاپور'],
  [/吉隆坡/g, 'کوالالامپور'],
  [/曼谷/g, 'بانکوک'],
  [/河内|河內/g, 'هانوی'],
  [/胡志明市|胡志明/g, 'هو شی منه'],
  [/马尼拉|馬尼拉/g, 'مانیل'],
  [/雅加达|雅加達/g, 'جاکارتا'],
  [/东京|東京/g, 'توکیو'],
  [/大阪/g, 'اوساکا'],
  [/首尔|首爾/g, 'سئول'],
  [/台北/g, 'تایپه'],
  [/高雄/g, 'کائوهسیونگ'],
  [/香港/g, 'هنگ‌کنگ'],
  [/澳门|澳門/g, 'ماکائو'],
  [/上海/g, 'شانگهای'],
  [/北京/g, 'پکن'],
  [/广州|廣州/g, 'گوانگجو'],
  [/深圳/g, 'شنژن'],
  [/悉尼/g, 'سیدنی'],
  [/墨尔本|墨爾本/g, 'ملبورن'],
  [/奥克兰|奧克蘭/g, 'اوکلند'],
  [/约翰内斯堡/g, 'یوهانسبورگ'],
  [/开罗|開羅/g, 'قاهره'],
  [/美国|美/g, 'آمریکا'],
  [/加拿大|加拿大/g, 'کانادا'],
  [/英国|英國/g, 'بریتانیا'],
  [/德国|德國/g, 'آلمان'],
  [/法国|法國/g, 'فرانسه'],
  [/荷兰|荷蘭/g, 'هلند'],
  [/意大利/g, 'ایتالیا'],
  [/西班牙/g, 'اسپانیا'],
  [/葡萄牙/g, 'پرتغال'],
  [/瑞典/g, 'سوئد'],
  [/挪威/g, 'نروژ'],
  [/芬兰|芬蘭/g, 'فنلاند'],
  [/丹麦|丹麥/g, 'دانمارک'],
  [/波兰|波蘭/g, 'لهستان'],
  [/乌克兰|烏克蘭/g, 'اوکراین'],
  [/俄罗斯|俄羅斯/g, 'روسیه'],
  [/土耳其/g, 'ترکیه'],
  [/巴西/g, 'برزیل'],
  [/阿根廷/g, 'آرژانتین'],
  [/印度/g, 'هند'],
  [/巴基斯坦/g, 'پاکستان'],
  [/孟加拉/g, 'بنگلادش'],
  [/泰国|泰國/g, 'تایلند'],
  [/越南/g, 'ویتنام'],
  [/菲律宾|菲律賓/g, 'فیلیپین'],
  [/印尼|印度尼西亚/g, 'اندونزی'],
  [/马来西亚|馬來西亞/g, 'مالزی'],
  [/日本/g, 'ژاپن'],
  [/韩国|韓國/g, 'کره جنوبی'],
  [/朝鲜|朝鮮/g, 'کره شمالی'],
  [/中国|中國/g, 'چین'],
  [/台湾|台灣/g, 'تایوان'],
  [/澳大利亚|澳大利亞|澳洲/g, 'استرالیا'],
  [/新西兰|新西蘭/g, 'نیوزیلند'],
  [/阿联酋|阿聯酋/g, 'امارات'],
  [/沙特/g, 'عربستان'],
  [/伊朗/g, 'ایران'],
  [/以色列/g, 'اسرائیل'],
  [/南非/g, 'آفریقای جنوبی'],
  [/埃及/g, 'مصر'],
  [/瑞士/g, 'سوئیس'],
  [/奥地利|奧地利/g, 'اتریش'],
  [/希腊|希臘/g, 'یونان'],
  [/捷克/g, 'چک'],
  [/匈牙利/g, 'مجارستان'],
  [/罗马尼亚|羅馬尼亞/g, 'رومانی'],
  [/保加利亚|保加利亞/g, 'بلغارستان'],
  [/爱尔兰|愛爾蘭/g, 'ایرلند'],
  [/冰岛|冰島/g, 'ایسلند'],
  [/爱沙尼亚|愛沙尼亞/g, 'استونی'],
  [/拉脱维亚|拉脫維亞/g, 'لتونی'],
  [/立陶宛/g, 'لیتوانی'],
  [/塞尔维亚|塞爾維亞/g, 'صربستان'],
  [/克罗地亚|克羅地亞/g, 'کرواسی'],
  [/斯洛伐克/g, 'اسلواکی'],
  [/斯洛文尼亚|斯洛文尼亞/g, 'اسلوونی'],
  [/阿尔巴尼亚|阿爾巴尼亞/g, 'آلبانی'],
  [/北马其顿|北馬其頓/g, 'مقدونیه شمالی'],
  [/波多黎各/g, 'پورتوریکو'],
  [/巴拿马|巴拿馬/g, 'پاناما'],
  [/智利/g, 'شیلی'],
  [/秘鲁|秘魯/g, 'پرو'],
  [/哥伦比亚|哥倫比亞/g, 'کلمبیا'],
  [/委内瑞拉|委內瑞拉/g, 'ونزوئلا'],
  [/厄瓜多尔|厄瓜多爾/g, 'اکوادور'],
  [/哥斯达黎加|哥斯達黎加/g, 'کاستاریکا'],
  [/摩洛哥/g, 'مراکش'],
  [/突尼斯/g, 'تونس'],
  [/阿尔及利亚|阿爾及利亞/g, 'الجزایر'],
  [/尼日利亚|奈及利亞/g, 'نیجریه'],
  [/肯尼亚|肯尼亞/g, 'کنیا'],
  [/哈萨克斯坦/g, 'قزاقستان'],
  [/乌兹别克斯坦|烏茲別克/g, 'ازبکستان'],
  [/吉尔吉斯斯坦|吉爾吉斯/g, 'قرقیزستان'],
  [/蒙古/g, 'مغولستان'],
  [/柬埔寨/g, 'کامبوج'],
  [/老挝|老撾/g, 'لائوس'],
  [/缅甸|緬甸/g, 'میانمار'],
  [/尼泊尔|尼泊爾/g, 'نپال'],
]

for (const [pattern, value] of FA_PLACES) FA_TOKENS.unshift([pattern, value])

const CJK = /[\u3400-\u9fff\uf900-\ufaff\u3000-\u303f\uff00-\uffef\uac00-\ud7af]/
// ⚠️ جداگانه و با `g`: بدون per-flag replace فقط **اولین** بخش چینی حذف می‌شود و
// بقیه در رابط کاربر می‌مانند (۱۰ برچسب در تست واقعی همین را لو داد).
const CJK_RUNS = /[\u3400-\u9fff\uf900-\ufaff]+/g

export function hasCjk(value: string): boolean {
  CJK_RUNS.lastIndex = 0
  return CJK.test(value)
}

export function displayName(node: NodeInfo, index = 0): string {
  const raw = String(node.name || '').trim()
  const transport = `${node.protocol}/${node.network || 'ws'}`
  if (!raw) return `گره ${index + 1} · ${transport}`
  if (!hasCjk(raw)) return raw
  let out = raw
  for (const [pattern, value] of FA_TOKENS) out = out.replace(pattern, ` ${value} `)
  // نگهبانِ آخر: هر کاراکتر شرق‌آسیایی (از جمله نقطه‌گذاران تمام‌عرض مثل «：»
  // و «｜») باید حذف شود — نه فقط هانزی. اگر روزی چیزی جا بماند، در تست
  // connect.test.ts می‌شکند.
  out = out
    .replace(CJK_RUNS, ' ')
    .replace(/[\u3000-\u303f\uff00-\uffef]/g, ' ')
    .replace(/[|｜]+/g, ' · ')
    .replace(/\s*·\s*/g, ' · ')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/^[·\-\/.\s]+|[·\-\/.\s]+$/g, '')
  if (!out || !/[\u0600-\u06ff a-zA-Z0-9]/.test(out)) out = ''
  return out ? `${out} · ${transport}` : `گره ${index + 1} · ${transport}`
}

export function describeNode(node: NodeInfo): string {
  const transport = node.network || 'tcp'
  const security = node.security === 'reality' ? '+reality' : node.security === 'tls' ? '+tls' : ''
  return `${node.protocol}/${transport}${security}:${node.port}`
}
