/**
 * 账号级「每日流量」账本 + 多账号故障切换策略。
 *
 * ## 要解决的问题
 *
 * 一个 Cloudflare 账号每天能扛的量是有上限的（官方配额或运营者自设的软预算），
 * 而原内核只有**单连接**熔断 `dataBudgetMB`：没有跨连接的日累计，也就无法回答
 * 「今天还剩多少」和「吃完之后切到哪个账号」。
 *
 * ## 设计边界
 *
 * - **本账号**在 KV 里记账（`QUOTA:<day>:<id>`）。字节数先在 isolate 内存累加，
 *   攒够 `FLUSH_BYTES` 才写一次 KV —— KV 免费版每天只有 1000 次写（AGENTS §1.30），
 *   逐连接写会把配额吃光，连带面板「保存配置」一起失败；
 * - **对端账号**不共享 KV（不同账号 = 不同命名空间），只能靠带令牌的 HTTP 探测
 *   读取；探测失败按「未知」处理，**绝不按「无流量」处理**，否则恰好会在最该切换
 *   的时候把流量压到已经吃满的账号上；
 * - 熔断判定用**严格大于**，等于上限时仍可用（与 `TrafficMeter` 口径一致）；
 * - 选择策略是「顺序优先 + 粘性」：不因瞬时抖动让全体客户端迁移。
 *
 * 纯逻辑、无运行时依赖：Worker / Node / 单元测试里行为一致。
 */

/** 一个可切换的账号（本账号或已部署的对端面板） */
export interface AccountSpec {
  /** 稳定 ID，账本键的一部分；改名不会丢历史用量 */
  id: string
  /** 面板展示名 */
  name: string
  /** 每日预算（GB）；0 = 不限 */
  dailyGB: number
  /** 是否参与选择 */
  enabled: boolean
  /** 对端面板基址（留空 = 本账号） */
  baseUrl?: string
}

/** 账本键前缀（KV） */
export const LEDGER_PREFIX = 'QUOTA:'
/** 粘性选择的 KV 键 */
export const ACTIVE_KEY = 'QUOTA:ACTIVE'
/** 内存累加到多少字节才落一次 KV */
export const FLUSH_BYTES = 4 * 1024 * 1024
/** 账本每天最多写 KV 多少次（给配置写入留余量，见 AGENTS §1.30） */
export const MAX_LEDGER_WRITES_PER_DAY = 800
/** 账号池上限：再多也没意义，且会拖爆面板接口的 CPU 预算 */
export const MAX_ACCOUNTS = 12
/** 没有配置账号池时，本账号在账本里的 ID / 展示名 */
export const SELF_ACCOUNT_ID = 'self'
export const SELF_ACCOUNT_NAME = 'حساب-اصلی'
/** 订阅 TTL：常态一天；刚切换或接近吃满时压到 5 分钟，让客户端尽快重取 */
export const SUB_TTL_NORMAL = 86_400
export const SUB_TTL_URGENT = 300
/** 达到该百分比就提前压缩 TTL，避免客户端拿着吃满账号的订阅干等 */
export const DRAIN_WARN_PERCENT = 90

const GB = 1024 * 1024 * 1024

export function gbToBytes(gb: number): number {
  return Math.max(0, Math.round((Number.isFinite(gb) ? gb : 0) * GB))
}

export function bytesToGB(bytes: number): number {
  return Math.max(0, Number.isFinite(bytes) ? bytes : 0) / GB
}

/** 展示用 GB 文本（面板与诊断共用，避免出现两种小数位） */
export function formatGB(bytes: number, digits = 2): string {
  return bytesToGB(bytes).toFixed(digits)
}

/** UTC 日界：与 Cloudflare 按自然日重置的口径一致 */
export function dayKey(now: number = Date.now()): string {
  return new Date(now).toISOString().slice(0, 10)
}

export function ledgerKey(day: string, accountId: string): string {
  return `${LEDGER_PREFIX}${day}:${accountId}`
}

/** 距下一次 UTC 零点还有多少秒（面板显示「还有多久重置」） */
export function secondsToReset(now: number = Date.now()): number {
  const next = (Math.floor(now / 86_400_000) + 1) * 86_400_000
  return Math.max(0, Math.round((next - now) / 1000))
}

/**
 * 解析运营者写的账号池，接受两种写法（在 env 里手写 JSON 太容易漏引号）：
 *
 *   `[{"id":"a1","name":"主号","dailyGB":250,"baseUrl":"https://b.example.com"}]`
 *   `主号=250 | 备用一=100:https://c.example.com | 停用=0`
 *
 * 非法条目跳过而不是抛错：一个写坏的账号不能让面板整个不可用。
 */
export function parseAccounts(raw: string | null | undefined): AccountSpec[] {
  const text = (raw || '').trim()
  if (!text) return []
  const list = text.startsWith('[')
    ? parseJsonAccounts(text)
    // 以 `{` 开头是「单个对象」这类误写：速记语法里没有对象，整段忽略比
    // 把它当成一个叫 `{"name"` 的账号安全得多。
    : text.startsWith('{')
      ? []
      : parseShorthandAccounts(text)
  return normalizeAccounts(list)
}

function parseJsonAccounts(text: string): AccountSpec[] {
  let parsed: unknown
  try {
    parsed = JSON.parse(text)
  } catch {
    return []
  }
  if (!Array.isArray(parsed)) return []
  return parsed
    .map((item, i) => coerceAccount(item, i))
    .filter((x): x is AccountSpec => x !== null)
}

function parseShorthandAccounts(text: string): AccountSpec[] {
  return text
    .split('|')
    .map((chunk) => chunk.trim())
    .filter(Boolean)
    .map((chunk, i): AccountSpec | null => {
      if (chunk.includes('{') || chunk.includes('}')) return null
      // 语法：`名字=GB` 或 `名字=GB:https://peer.example.com`（不带 = 的整段都算名字）
      const eq = chunk.indexOf('=')
      const name = (eq >= 0 ? chunk.slice(0, eq) : chunk).trim()
      if (!name) return null
      const rest = eq >= 0 ? chunk.slice(eq + 1).trim() : ''
      // GB 与 URL 用第一个冒号分隔：URL 自己带 `https:`，只能切一次
      const colon = rest.indexOf(':')
      const gbText = colon >= 0 ? rest.slice(0, colon).trim() : rest
      const urlText = colon >= 0 ? rest.slice(colon + 1).trim() : ''
      const gb = Number.parseFloat(gbText)
      const item: AccountSpec = {
        id: stableId(name, i),
        name,
        dailyGB: Number.isFinite(gb) && gb >= 0 ? gb : 0,
        enabled: !/^(off|disabled|停用)/i.test(name),
      }
      if (urlText) item.baseUrl = urlText
      return item
    })
    .filter((x): x is AccountSpec => x !== null)
}

function coerceAccount(item: unknown, index: number): AccountSpec | null {
  if (!item || typeof item !== 'object') return null
  const o = item as Record<string, unknown>
  const name = String(o.name ?? o.id ?? '').trim()
  if (!name) return null
  const gb = Number(o.dailyGB ?? o.dailyGb ?? o.gb ?? 0)
  const url = String(o.baseUrl ?? o.url ?? '').trim()
  return {
    id: String(o.id ?? '').trim() || stableId(name, index),
    name,
    dailyGB: Number.isFinite(gb) && gb >= 0 ? Math.min(gb, 100_000) : 0,
    enabled: o.enabled !== false && o.enabled !== 'false',
    baseUrl: url || undefined,
  }
}

function stableId(name: string, index: number): string {
  const ascii = name
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
  // 非拉丁名（中文/波斯文）直接用原字：账本键里出现「主号」完全没问题
  // （KV 键允许 UTF-8），而退化成 `acct-1` 会让「调整池子顺序」静默丢历史用量。
  if (ascii) return ascii
  const clean = name.replace(/\s+/g, '-').slice(0, 40)
  return clean || `acct-${index + 1}`
}

/** 去重 ID、限制条数、去掉尾部斜杠 */
export function normalizeAccounts(list: AccountSpec[]): AccountSpec[] {
  const seen = new Set<string>()
  const out: AccountSpec[] = []
  for (const item of list) {
    if (!item || !item.id || seen.has(item.id)) continue
    seen.add(item.id)
    out.push({
      ...item,
      name: item.name || item.id,
      dailyGB: Math.max(0, Math.round((Number.isFinite(item.dailyGB) ? item.dailyGB : 0) * 100) / 100),
      enabled: item.enabled !== false,
      baseUrl: item.baseUrl ? item.baseUrl.replace(/\/+$/, '') : undefined,
    })
    if (out.length >= MAX_ACCOUNTS) break
  }
  return out
}

/** 没有账号池配置时的单账号池 */
export function defaultPool(accountId?: string): AccountSpec[] {
  return [{ id: accountId?.trim() || SELF_ACCOUNT_ID, name: SELF_ACCOUNT_NAME, dailyGB: 0, enabled: true }]
}

/** 账本用到的最小存储接口（与 `Store` 兼容，便于测试替身） */
export interface LedgerStore {
  get(key: string): Promise<string | null>
  put(key: string, value: string): Promise<void>
}

/**
 * isolate 内的日账本累加器。
 *
 * `credit()` 是 O(1) 且**零 I/O**，只有跨过阈值或调用方显式 `flush()` 才写 KV。
 * 多 isolate 并发时各自累加、各自读改写（`get` 后 `put` 求和），误差只在最后一次
 * 刷新窗口内 —— 对「软预算熔断」足够，且远好于完全不记账。
 */
export class DailyLedger {
  private pending = 0
  private flushed = 0
  private lastFlushAt = 0
  private writeDay = ''
  private writesToday = 0

  constructor(
    private readonly flushBytes: number = FLUSH_BYTES,
    private readonly maxWritesPerDay: number = MAX_LEDGER_WRITES_PER_DAY
  ) {}

  credit(bytes: number): void {
    if (!Number.isFinite(bytes) || bytes === 0) return
    this.pending = Math.max(0, this.pending + Math.floor(bytes))
  }

  get pendingBytes(): number {
    return this.pending
  }

  /** 本 isolate 已观测到的累计量（诊断用，不含其它 isolate） */
  get accountedBytes(): number {
    return this.flushed + this.pending
  }

  get writes(): number {
    return this.writesToday
  }

  /**
   * 落盘（把待写的量并进 KV 账本）。
   *
   * `minBytes` 让调用方临时压低门槛：一条隧道**结束**时只剩 200 KB，也应当立刻
   * 记进「今日用量」——否则看视频十分钟，面板上还是 0 B，而这正是这个功能要回答
   * 的问题。写预算（`maxWritesPerDay`）仍然拦住任何刷写口的尝试。
   */
  async flush(
    store: LedgerStore,
    accountId: string,
    now: number = Date.now(),
    minBytes: number = this.flushBytes
  ): Promise<{ wrote: boolean; total: number; reason: string }> {
    const day = dayKey(now)
    if (day !== this.writeDay) {
      this.writeDay = day
      this.writesToday = 0
    }
    if (this.pending <= 0) return { wrote: false, total: 0, reason: 'empty' }
    if (this.pending < minBytes && now - this.lastFlushAt < 300_000) {
      return { wrote: false, total: this.pending, reason: 'below-threshold' }
    }
    if (this.writesToday >= this.maxWritesPerDay) {
      return { wrote: false, total: this.pending, reason: 'write-budget' }
    }
    const stored = await readLedgerValue(store, ledgerKey(day, accountId))
    const total = stored + this.pending
    await store.put(ledgerKey(day, accountId), String(total))
    this.flushed += this.pending
    this.pending = 0
    this.lastFlushAt = now
    this.writesToday += 1
    return { wrote: true, total, reason: 'flushed' }
  }
}

async function readLedgerValue(store: LedgerStore, key: string): Promise<number> {
  const raw = await store.get(key)
  const n = Number(raw)
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : 0
}

/** 批量读取多个账号的已用量；pending 叠加本 isolate 未落盘部分 */
export async function readUsage(
  store: LedgerStore,
  accounts: AccountSpec[],
  day: string = dayKey(),
  pendingFor?: (id: string) => number
): Promise<Map<string, number>> {
  const out = new Map<string, number>()
  for (const a of accounts) {
    const stored = await readLedgerValue(store, ledgerKey(day, a.id))
    out.set(a.id, stored + Math.max(0, pendingFor ? pendingFor(a.id) : 0))
  }
  return out
}

export interface AccountReading {
  account: AccountSpec
  usedBytes: number
  limitBytes: number
  /** 剩余字节；不限时为 null */
  remainingBytes: number | null
  /** 0–100；不限时为 null */
  percent: number | null
  drained: boolean
  /** 对端探测失败：用量未知，不参与「吃满」判定 */
  unknown: boolean
}

export function readAccount(account: AccountSpec, usedBytes: number, unknown = false): AccountReading {
  const limitBytes = gbToBytes(account.dailyGB)
  const used = Math.max(0, Math.floor(usedBytes))
  const remaining = limitBytes > 0 ? Math.max(0, limitBytes - used) : null
  return {
    account,
    usedBytes: used,
    limitBytes,
    remainingBytes: remaining,
    percent: limitBytes > 0 ? Math.min(100, Math.round((used / limitBytes) * 100)) : null,
    drained: !unknown && limitBytes > 0 && used > limitBytes,
    unknown,
  }
}

export interface PoolStatus {
  day: string
  secondsToReset: number
  rows: AccountReading[]
  /** 当前应当对外提供的账号 */
  activeId: string
  activeName: string
  /** 启用账号全部吃满 —— 订阅需要提示客户端换线 */
  exhausted: boolean
  /** 没有任何启用账号 */
  allDisabled: boolean
  /** 粘性账号与本次选出的账号不同（面板据此提示「已切换」） */
  rotated: boolean
  reason: 'single' | 'active' | 'rotated' | 'all-drained' | 'all-disabled'
}

/**
 * 选择策略。
 *
 * @param sticky 上次选出的账号（KV `QUOTA:ACTIVE`）。只要它还活着就**继续用它**，
 *   这样订阅里的地址保持稳定；它吃满或被停用时才轮转到下一个启用账号。
 */
export function poolStatus(
  accounts: AccountSpec[],
  usage: Map<string, number>,
  opts: { now?: number; stickyId?: string | null; unknownIds?: Iterable<string> } = {}
): PoolStatus {
  const now = opts.now ?? Date.now()
  const unknown = new Set(opts.unknownIds ?? [])
  const pool = accounts.length ? accounts : defaultPool()
  const rows = pool.map((a) => readAccount(a, usage.get(a.id) ?? 0, unknown.has(a.id)))
  const enabled = rows.filter((r) => r.account.enabled)
  const day = dayKey(now)
  const fallback = rows[0]!
  if (enabled.length === 0) {
    return {
      day,
      secondsToReset: secondsToReset(now),
      rows,
      activeId: fallback.account.id,
      activeName: fallback.account.name,
      exhausted: false,
      allDisabled: true,
      rotated: false,
      reason: 'all-disabled',
    }
  }
  const sticky = opts.stickyId ? enabled.find((r) => r.account.id === opts.stickyId && !r.drained) : undefined
  const chosen = sticky ?? enabled.find((r) => !r.drained) ?? null
  if (!chosen) {
    return {
      day,
      secondsToReset: secondsToReset(now),
      rows,
      activeId: enabled[0]!.account.id,
      activeName: enabled[0]!.account.name,
      exhausted: true,
      allDisabled: false,
      rotated: Boolean(opts.stickyId),
      reason: 'all-drained',
    }
  }
  return {
    day,
    secondsToReset: secondsToReset(now),
    rows,
    activeId: chosen.account.id,
    activeName: chosen.account.name,
    exhausted: false,
    allDisabled: false,
    rotated: Boolean(opts.stickyId) && opts.stickyId !== chosen.account.id,
    reason: pool.length === 1 ? 'single' : opts.stickyId && opts.stickyId !== chosen.account.id ? 'rotated' : 'active',
  }
}

/**
 * 对端探测的返回体（紧凑，不含账号名、域名与任何密钥）。
 *
 * ⚠️ 必须报**本部署自己那条账号**的用量，而不是 `activeId` 那条：对端如果已经轮转到池子里
 * 的第三家，把第三家的数字回给探测者，等于让探测者以为「这台还有量」—— 恰好会把客户端引到
 * 最该避开的那台上。`active` 字段单独带上，供面板展示它自己切到了谁。
 */
export function peerSnapshot(status: PoolStatus & { localId?: string }): string {
  const row =
    status.rows.find((r) => r.account.id === (status.localId ?? status.activeId)) ??
    status.rows.find((r) => r.account.id === status.activeId) ??
    status.rows[0]!
  return JSON.stringify({
    v: 1,
    day: status.day,
    used: row.usedBytes,
    limit: row.limitBytes,
    drained: row.drained,
    unknown: row.unknown,
    reset: status.secondsToReset,
    exhausted: status.exhausted,
    active: status.activeId,
  })
}

export interface PeerReading {
  ok: boolean
  day?: string
  usedBytes?: number
  limitBytes?: number
  drained?: boolean
  exhausted?: boolean
  error?: string
}

/**
 * 解析对端快照。**任何异常都归一为 `ok:false`**：调用方据此把该账号标为
 * 「用量未知」，宁可继续用本账号，也不要因为探测失败就迁到疑似吃满的对端。
 */
export function parsePeerSnapshot(raw: string): PeerReading {
  let o: unknown
  try {
    o = JSON.parse(raw)
  } catch {
    return { ok: false, error: 'unparseable' }
  }
  if (!o || typeof o !== 'object') return { ok: false, error: 'bad-shape' }
  const p = o as Record<string, unknown>
  if (typeof p.used !== 'number' || !Number.isFinite(p.used)) return { ok: false, error: 'bad-used' }
  return {
    ok: true,
    day: typeof p.day === 'string' ? p.day : undefined,
    usedBytes: Math.max(0, Math.floor(p.used)),
    limitBytes: typeof p.limit === 'number' && Number.isFinite(p.limit) ? Math.max(0, Math.floor(p.limit)) : 0,
    drained: p.drained === true,
    exhausted: p.exhausted === true,
  }
}

/** 对端快照的日界校验：跨日的快照一律视为未知 */
export function peerIsFresh(peer: PeerReading, day: string): boolean {
  return peer.ok && peer.day === day
}

/** 订阅 TTL：刚切换或接近吃满时压到分钟级，让客户端尽快拿到新账号的地址 */
export function subscriptionTtl(status: PoolStatus, justSwitched = false): number {
  if (justSwitched || status.rotated || status.exhausted) return SUB_TTL_URGENT
  const active = status.rows.find((r) => r.account.id === status.activeId)
  if (active && active.percent !== null && active.percent >= DRAIN_WARN_PERCENT) return SUB_TTL_URGENT
  return SUB_TTL_NORMAL
}
