/**
 * 配额运行时胶水：把 `quota.ts` 的纯逻辑接到 Store / env / 数据面热路径上。
 *
 * 拆成两个文件是有意的：`quota.ts` 里没有任何 I/O，可以在单元测试里直接构造
 * 时间戳与用量表；这里的单例（ledger、粘性账号缓存）是 isolate 级的，
 * 与 `probe.ts` / `relay.ts` 的既有口径一致 —— 只缓存纯数据，绝不跨请求缓存 Store。
 */
import type { Env, UserConfig } from './types'
import type { Store } from './store'
import {
  ACTIVE_KEY,
  DailyLedger,
  LEDGER_PREFIX,
  dayKey,
  defaultPool,
  parseAccounts,
  parsePeerSnapshot,
  SELF_ACCOUNT_NAME,
  peerIsFresh,
  peerSnapshot,
  poolStatus,
  subscriptionTtl,
  type AccountSpec,
  type PoolStatus,
} from './quota'

/** isolate 级账本。跨日自动重置累计写次数（见 DailyLedger.flush） */
const ledger = new DailyLedger()

/** 数据面热路径调用：只加内存计数，绝不做 I/O */
export function creditTraffic(bytes: number): void {
  ledger.credit(bytes)
}

/** 本 isolate 未落盘部分（面板/诊断读数要叠加它，否则会少算最近几 MB） */
export function pendingTraffic(): number {
  return ledger.pendingBytes
}

/**
 * 隧道结束时立刻结算的最小字节数。
 *
 * 4 MiB 的常规门槛是为 KV 写配额设的，但「一条连接结束」是天然的批量点：
 * 此时写一次，既不会增加写次数上限的压力（一天 800 次），又能让面板的
 * 「今日用量」在用户用完之后就是真的。低于这个值就继续攒着。
 */
export const CLOSE_FLUSH_BYTES = 64 * 1024

/** 由数据面注册：给它一个「写账本」的能力，协议层本身不碰 Store */
let flushSink: ((minBytes: number) => Promise<unknown>) | null = null

export function setLedgerFlushSink(sink: ((minBytes: number) => Promise<unknown>) | null): void {
  flushSink = sink
}

/**
 * 隧道收尾调用。刻意是 fire-and-forget：
 * 记账永远不能把一条正常的连接弄断，也不能抛到 hibernation 事件里。
 */
export function settleTraffic(minBytes: number = CLOSE_FLUSH_BYTES): void {
  if (!flushSink) return
  if (ledger.pendingBytes < minBytes) return
  void Promise.resolve(flushSink(minBytes)).catch(() => {
    /* 写失败：留在 pending 里，下一次结算再试 */
  })
}

/** 供数据面在 `setLedgerFlushSink` 里复用：把本账号待写的量写进 KV */
export async function flushLedgerNow(store: Store, config: UserConfig, env: Env, minBytes: number): Promise<void> {
  const pool = accountPool(config, env)
  await ledger.flush(store as unknown as Parameters<typeof ledger.flush>[0], localAccountId(pool), Date.now(), minBytes)
}

export function ledgerDiagnostics(): { pending: number; accounted: number; writes: number } {
  return { pending: ledger.pendingBytes, accounted: ledger.accountedBytes, writes: ledger.writes }
}

/** 账号池：KV 配置优先（面板可改），其次 env，最后单账号 */
export function accountPool(config: UserConfig, env: Env): AccountSpec[] {
  const fromConfig = parseAccounts(config.accountsRaw)
  if (fromConfig.length) return fromConfig
  const fromEnv = parseAccounts(env.DARLI_ACCOUNTS)
  if (fromEnv.length) return fromEnv
  const budget = Number(config.dailyGB ?? 0)
  return [{ id: 'self', name: SELF_ACCOUNT_NAME, dailyGB: Number.isFinite(budget) && budget > 0 ? budget : 0, enabled: true }]
}

/**
 * 池子里代表**本部署账号**的那一项。
 *
 * 判定依据是「有没有 baseUrl」：没配基址的就是本地账号（对端才需要跨账号探测）。
 * 账本必须写在它的 id 下，否则数据面记的账与面板读的账对不上。
 */
export function localAccountId(pool: AccountSpec[]): string {
  const local = pool.find((a) => !a.baseUrl)
  return local?.id ?? 'self'
}

/** 粘性账号缓存：只缓存**值**，且带日界，跨日立即失效 */
let stickyCache: { day: string; id: string | null } = { day: '', id: null }

export function clearQuotaCaches(): void {
  stickyCache = { day: '', id: null }
}

/** 测试/诊断用：丢弃 isolate 内未落盘的计数（不写 KV） */
export function resetQuotaLedger(): void {
  ledger.credit(-ledger.pendingBytes)
}

async function readSticky(store: Store, day: string): Promise<string | null> {
  if (stickyCache.day === day) return stickyCache.id
  const raw = await store.get(ACTIVE_KEY)
  let id: string | null = null
  if (raw) {
    try {
      const o = JSON.parse(raw) as { day?: string; id?: string }
      if (o.day === day && typeof o.id === 'string') id = o.id
    } catch {
      id = null
    }
  }
  stickyCache = { day, id }
  return id
}

/** 面板「立即切换」：写入粘性账号（每天最多几次，可以忽略 KV 配额） */
export async function setStickyAccount(store: Store, id: string, now = Date.now()): Promise<void> {
  const day = dayKey(now)
  await store.put(ACTIVE_KEY, JSON.stringify({ day, id }))
  stickyCache = { day, id }
}

export interface QuotaSnapshotBody extends PoolStatus {
  /** 本 isolate 已落盘 + 未落盘的合计（诊断用） */
  accountedBytes: number
  /** 是否配置了多账号池 */
  pooled: boolean
  /** 池子里哪一项代表本部署（无 baseUrl 的那一项） */
  localId: string
  /** 本账号今天是否已吃满 —— 这才是「该把客户端引走」的信号 */
  localDrained: boolean
  /** 有备用订阅地址、且探测确认仍有余量的账号数 */
  failoverReady: number
  /** 引走开关（config.failoverEnabled） */
  failoverEnabled: boolean
}

/**
 * 读一份完整快照：落盘待写字节 → 读各账号用量 → 套选择策略。
 *
 * `probe` 注入是为了单元测试能替换网络；默认不探测（对端用量未知时
 * 按「未超限」处理，见 quota.ts 头部说明）。
 */
export async function snapshotQuota(
  store: Store,
  config: UserConfig,
  env: Env,
  opts: { now?: number; probe?: (url: string, token: string) => Promise<string | null> } = {}
): Promise<QuotaSnapshotBody> {
  const now = opts.now ?? Date.now()
  const pool = accountPool(config, env)
  const day = dayKey(now)

  const localId = localAccountId(pool)
  // 先把本账号待写的量落进账本，读数才不含「刚跑掉的几十 MB」
  const flushed = await ledger.flush(store, localId, now)
  const unknown: string[] = []
  const usage = new Map<string, number>()
  for (const a of pool) {
    const stored = Number(await store.get(`${LEDGER_PREFIX}${day}:${a.id}`))
    const base = Number.isFinite(stored) && stored > 0 ? Math.floor(stored) : 0
    if (a.id === localId) {
      usage.set(a.id, base + (flushed.wrote ? 0 : Math.max(0, ledger.pendingBytes)))
      continue
    }
    if (!a.baseUrl) {
      // 没有基址就无法探测：标记未知，不参与「已吃满」判定
      unknown.push(a.id)
      usage.set(a.id, base)
      continue
    }
    const token = env.QUOTA_PROBE_TOKEN ?? ''
    const fetcher = opts.probe ?? defaultProbe
    const raw = token ? await fetcher(`${a.baseUrl}/__quota?token=${encodeURIComponent(token)}`, token) : null
    const peer = parsePeerSnapshot(raw ?? '')
    if (!peerIsFresh(peer, day)) {
      unknown.push(a.id)
      usage.set(a.id, base)
    } else {
      usage.set(a.id, peer.usedBytes ?? base)
    }
  }

  const sticky = await readSticky(store, day)
  const status = poolStatus(pool, usage, { now, stickyId: sticky, unknownIds: unknown })
  const localRow = status.rows.find((r) => r.account.id === localId)
  const localDrained = status.exhausted || Boolean(localRow?.drained)
  const failoverEnabled = config.failoverEnabled === true
  const failoverReady = status.rows.filter(
    (r) => r.account.enabled && r.account.baseUrl && r.account.id !== localId && !r.drained && !r.unknown
  ).length
  return {
    ...status,
    accountedBytes: ledger.accountedBytes,
    pooled: pool.length > 1,
    localId,
    localDrained,
    failoverReady,
    failoverEnabled,
  }
}

async function defaultProbe(url: string, token: string): Promise<string | null> {
  try {
    const res = await fetch(url, {
      headers: { 'x-darli-probe': token.slice(0, 16), accept: 'application/json' },
      cf: { cacheTtl: 0 },
    } as RequestInit)
    if (!res.ok) return null
    return await res.text()
  } catch {
    return null
  }
}

/** `/__quota` 的应答体（只含用量与日界，不含账号名、域名、令牌） */
export function quotaProbeBody(snapshot: QuotaSnapshotBody): string {
  return peerSnapshot(snapshot)
}

/** 订阅要不要压 TTL：刚切换 / 已耗尽 / 接近吃满 */
export function subTtlFor(snapshot: QuotaSnapshotBody): number {
  return subscriptionTtl(snapshot, false)
}

/**
 * 本账号已吃满时，把订阅请求引到备用的**对端订阅地址**。
 *
 * 判定用 `localDrained`（本账号吃满）而不是 `exhausted`（全体吃满）：
 * 只要本账号满了就该把人引走，等到全池都满才引等于让用户白等一天。
 * 引走目标必须**探测确认仍有余量**：把客户端引到一个探测失败的账号，
 * 比让它继续用本账号更糟（探测失败常常正是因为那个账号也在挨打）。
 *
 * 顺序优先（池子写法即优先级），运营者控制的是一次性切换还是全量轮转。
 */
export function failoverTarget(snapshot: QuotaSnapshotBody): string | null {
  if (!snapshot.failoverEnabled || !snapshot.localDrained) return null
  for (const row of snapshot.rows) {
    if (!row.account.enabled || !row.account.baseUrl) continue
    if (row.account.id === snapshot.localId) continue
    if (row.drained || row.unknown) continue
    return row.account.baseUrl
  }
  return null
}
