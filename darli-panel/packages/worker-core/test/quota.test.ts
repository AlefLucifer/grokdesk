/**
 * 账号级日流量账本 + 多账号故障切换。
 *
 * 钉死四件事：
 *   1. **记账不烧 KV 配额** —— 阈值以下绝不写 KV，且当日写次数有硬上限；
 *   2. **日界按 UTC 重置**，跨日后旧账本不再影响判定；
 *   3. **选择有粘性** —— 粘性账号没吃满就不换，吃满才轮转，全吃满才算耗尽；
 *   4. **探测失败 = 用量未知**，未知账号永远不会被当成「还有余量」而吸走流量。
 */
import { describe, it, expect } from 'vitest'

import {
  ACTIVE_KEY,
  DailyLedger,
  LEDGER_PREFIX,
  MAX_ACCOUNTS,
  bytesToGB,
  dayKey,
  gbToBytes,
  ledgerKey,
  parseAccounts,
  parsePeerSnapshot,
  peerIsFresh,
  peerSnapshot,
  poolStatus,
  secondsToReset,
  SELF_ACCOUNT_NAME,
  subscriptionTtl,
} from '../src/quota'
import {
  accountPool,
  clearQuotaCaches,
  creditTraffic,
  failoverTarget,
  localAccountId,
  resetQuotaLedger,
  snapshotQuota,
} from '../src/quota-runtime'
import { DEFAULT_CONFIG } from '../src/config'
import { MemoryStore } from '../src/store'
import type { Env, UserConfig } from '../src/types'

const DAY = Date.UTC(2026, 4, 20, 13, 45, 0) // 2026-05-20T13:45:00Z

function cfg(over: Partial<UserConfig> = {}): UserConfig {
  return { ...DEFAULT_CONFIG, ...over } as UserConfig
}
const env: Env = {}
// 探测要求两侧共享令牌：没有令牌就绝不外发请求（见 quota-runtime 的 token 判定）
const probeEnv: Env = { QUOTA_PROBE_TOKEN: 'sekret' }

describe('单位换算与日界', () => {
  it('GB ↔ 字节互为逆运算', () => {
    expect(gbToBytes(1)).toBe(1024 * 1024 * 1024)
    expect(bytesToGB(gbToBytes(7.5))).toBeCloseTo(7.5, 6)
    expect(gbToBytes(-3)).toBe(0)
    expect(gbToBytes(Number.NaN)).toBe(0)
  })

  it('dayKey / secondsToReset 用 UTC 自然日', () => {
    expect(dayKey(DAY)).toBe('2026-05-20')
    expect(secondsToReset(DAY)).toBe(10 * 3600 + 15 * 60)
    expect(secondsToReset(Date.UTC(2026, 4, 21))).toBe(86_400)
    expect(ledgerKey('2026-05-20', 'self')).toBe(`${LEDGER_PREFIX}2026-05-20:self`)
  })
})

describe('账号池解析', () => {
  it('接受 JSON 数组', () => {
    const pool = parseAccounts('[{"id":"a1","name":"主号","dailyGB":250},{"name":"备用","dailyGB":100,"baseUrl":"https://b.example.com/"}]')
    expect(pool.length).toBe(2)
    expect(pool[0]!.id).toBe('a1')
    expect(pool[1]!.dailyGB).toBe(100)
    // 尾部斜杠去掉，拼 /sub 时不会出现 //
    expect(pool[1]!.baseUrl).toBe('https://b.example.com')
  })

  it('接受速记写法', () => {
    const pool = parseAccounts('主号=250 | 备用一=100:https://c.example.com | 停用=0')
    expect(pool.map((a) => a.name)).toEqual(['主号', '备用一', '停用'])
    expect(pool[0]!.dailyGB).toBe(250)
    expect(pool[1]!.baseUrl).toBe('https://c.example.com')
  })

  it('坏条目跳过而不是整体失败', () => {
    expect(parseAccounts('{"not":"an array"}')).toEqual([])
    expect(parseAccounts('[{},{"name":"ok","dailyGB":5},123]')).toHaveLength(1)
    expect(parseAccounts('   ')).toEqual([])
    expect(parseAccounts('[{"name":"x","dailyGB":"abc"}]')[0]!.dailyGB).toBe(0)
    // 键没加引号（JS 对象字面量）不是合法 JSON → 整段忽略，绝不落成名字叫 `{name` 的账号
    expect(parseAccounts('[{name:"x",dailyGB:5}]')).toEqual([])
    expect(parseAccounts('{"name":"x","dailyGB":5}')).toEqual([])
  })

  it('去重 ID、截断到上限', () => {
    const pool = parseAccounts(Array.from({ length: 30 }, (_, i) => `n${i}=10`).join(' | '))
    expect(pool.length).toBe(MAX_ACCOUNTS)
    const dupe = parseAccounts('[{"id":"x","name":"一"},{"id":"x","name":"二"}]')
    expect(dupe).toHaveLength(1)
  })

  it('没有配置时退化成单账号池（不限额）', () => {
    // نام حساب پیش‌فرض فارسی است: پنل فقط به اپراتور فارسی‌زبان سرو می‌دهد.
    expect(accountPool(cfg(), env)).toEqual([{ id: 'self', name: SELF_ACCOUNT_NAME, dailyGB: 0, enabled: true }])
    expect(accountPool(cfg({ dailyGB: 80 }), env)[0]!.dailyGB).toBe(80)
  })
})

describe('DailyLedger：阈值落盘与写配额', () => {
  it('阈值以下且未到刷新窗口 → 不写 KV', async () => {
    const store = new MemoryStore()
    const ledger = new DailyLedger(4 * 1024 * 1024, 800)
    ledger.credit(4 * 1024 * 1024)
    expect((await ledger.flush(store, 'self', DAY)).wrote).toBe(true)
    // 刚写过，5 分钟窗口内的小额只留在内存里
    ledger.credit(1000)
    const r = await ledger.flush(store, 'self', DAY + 10_000)
    expect(r.wrote).toBe(false)
    expect(r.reason).toBe('below-threshold')
    expect(ledger.pendingBytes).toBe(1000)
  })

  it('آستانهٔ پایین‌تر در پایان تونل، باقی‌مانده را فوراً در KV می‌گذارد', async () => {
    const store = new MemoryStore()
    const ledger = new DailyLedger(4 * 1024 * 1024, 800)
    // اول یک نوشتنِ نرمال انجام می‌شود تا پنجرهٔ ۵ دقیقه‌ای بسته باشد
    ledger.credit(4 * 1024 * 1024)
    expect((await ledger.flush(store, 'self', DAY)).wrote).toBe(true)
    ledger.credit(120 * 1024)
    // با آستانهٔ پیش‌فرض (۴MiB) و پنجرهٔ تازه، چیزی نوشته نمی‌شود
    const skipped = await ledger.flush(store, 'self', DAY + 1000)
    expect(skipped.wrote).toBe(false)
    expect(skipped.reason).toBe('below-threshold')
    // پایان اتصال با آستانهٔ ۶۴KiB: همان مقدار فوراً ثبت می‌شود
    const flushed = await ledger.flush(store, 'self', DAY + 2000, 64 * 1024)
    expect(flushed.wrote).toBe(true)
    expect(flushed.total).toBe(4 * 1024 * 1024 + 120 * 1024)
    expect(ledger.pendingBytes).toBe(0)
    expect(await store.get(ledgerKey('2026-05-20', 'self'))).toBe(String(4 * 1024 * 1024 + 120 * 1024))
  })

  it('跨过阈值才写，并且是累加而非覆盖', async () => {
    const store = new MemoryStore()
    const ledger = new DailyLedger(1000, 800)
    ledger.credit(600)
    expect((await ledger.flush(store, 'self', DAY)).wrote).toBe(true)
    ledger.credit(700)
    const r = await ledger.flush(store, 'self', DAY + 400_000)
    expect(r.total).toBe(1300)
    expect(await store.get(ledgerKey('2026-05-20', 'self'))).toBe('1300')
    expect(ledger.accountedBytes).toBe(1300)
    expect(ledger.pendingBytes).toBe(0)
  })

  it('当日写次数封顶（KV 免费版只有 1000 写/天）', async () => {
    const store = new MemoryStore()
    const ledger = new DailyLedger(1, 3)
    for (let i = 0; i < 6; i++) {
      ledger.credit(10)
      await ledger.flush(store, 'self', DAY + i * 400_000)
    }
    expect(ledger.writes).toBe(3)
    const blocked = await ledger.flush(store, 'self', DAY + 6 * 400_000)
    expect(blocked.wrote).toBe(false)
    expect(blocked.reason).toBe('write-budget')
  })

  it('跨日后写次数重置，且写入的是新日键', async () => {
    const store = new MemoryStore()
    const ledger = new DailyLedger(100, 800)
    ledger.credit(500)
    await ledger.flush(store, 'self', DAY)
    const nextDay = DAY + 86_400_000
    ledger.credit(700)
    const r = await ledger.flush(store, 'self', nextDay)
    expect(r.wrote).toBe(true)
    expect(await store.get(ledgerKey(dayKey(nextDay), 'self'))).toBe('700')
    expect(await store.get(ledgerKey('2026-05-20', 'self'))).toBe('500')
  })

  it('非正数与 NaN 不进账', () => {
    const ledger = new DailyLedger()
    ledger.credit(0)
    ledger.credit(-5)
    ledger.credit(Number.NaN)
    expect(ledger.pendingBytes).toBe(0)
  })
})

describe('poolStatus：粘性、轮转、耗尽', () => {
  const pool = parseAccounts('主号=100 | 备用一=100 | 备用二=100')

  it('未超限时保持粘性账号不变', () => {
    const usage = new Map([['主号', gbToBytes(30)], ['备用一', 0], ['备用二', 0]])
    const st = poolStatus(pool, usage, { now: DAY, stickyId: '主号' })
    expect(st.activeId).toBe('主号')
    expect(st.rotated).toBe(false)
    expect(st.exhausted).false
    expect(st.rows[0]!.percent).toBe(30)
    expect(st.rows[0]!.remainingBytes).toBe(gbToBytes(70))
  })

  it('粘性账号吃满后轮转到下一个启用账号', () => {
    const usage = new Map([['主号', gbToBytes(101)], ['备用一', gbToBytes(5)], ['备用二', 0]])
    const st = poolStatus(pool, usage, { now: DAY, stickyId: '主号' })
    expect(st.activeId).toBe('备用一')
    expect(st.rotated).toBe(true)
    expect(st.reason).toBe('rotated')
    expect(st.exhausted).toBe(false)
  })

  it('等于上限仍可用（严格大于才熔断）', () => {
    const st = poolStatus([pool[0]!], new Map([['主号', gbToBytes(100)]]), { now: DAY })
    expect(st.rows[0]!.drained).toBe(false)
    expect(st.exhausted).toBe(false)
  })

  it('全部吃满 → exhausted，并给出可展示的兜底账号', () => {
    const usage = new Map(pool.map((a) => [a.id, gbToBytes(120)]))
    const st = poolStatus(pool, usage, { now: DAY, stickyId: '主号' })
    expect(st.exhausted).toBe(true)
    expect(st.reason).toBe('all-drained')
    expect(st.activeId).toBe('主号')
  })

  it('dailyGB=0 表示不限，永远不会被判吃满', () => {
    const st = poolStatus(parseAccounts('自由=0'), new Map([['自由', gbToBytes(9999)]]), { now: DAY })
    expect(st.rows[0]!.percent).toBeNull()
    expect(st.rows[0]!.drained).toBe(false)
    expect(st.exhausted).toBe(false)
  })

  it('全部停用 → allDisabled', () => {
    const st = poolStatus([{ id: 'x', name: 'x', dailyGB: 10, enabled: false }], new Map(), { now: DAY })
    expect(st.allDisabled).toBe(true)
    expect(st.reason).toBe('all-disabled')
  })

  it('未知账号不参与「已吃满」判定', () => {
    const st = poolStatus(pool, new Map([['主号', gbToBytes(500)]]), { now: DAY, unknownIds: ['主号'] })
    expect(st.rows[0]!.drained).toBe(false)
    expect(st.exhausted).toBe(false)
  })
})

describe('对端快照', () => {
  it('解析正常快照并判定日界', () => {
    const raw = peerSnapshot(poolStatus(parseAccounts('主号=100'), new Map([['主号', gbToBytes(40)]]), { now: DAY }))
    const peer = parsePeerSnapshot(raw)
    expect(peer.ok).toBe(true)
    expect(peer.usedBytes).toBe(gbToBytes(40))
    expect(peerIsFresh(peer, '2026-05-20')).toBe(true)
    expect(peerIsFresh(peer, '2026-05-19')).toBe(false)
  })

  it('快照报本账号用量，不是轮转后的 active 账号', () => {
    const pool = parseAccounts('main=1 | peer=50:https://p.example.com | third=50:https://t.example.com')
    const usage = new Map([
      ['main', gbToBytes(5)],
      ['peer', 0],
      ['third', 0],
    ])
    const status = poolStatus(pool, usage, { now: DAY })
    expect(status.activeId).toBe('peer')
    const parsed = parsePeerSnapshot(peerSnapshot({ ...status, localId: 'main' } as never))
    expect(parsed.usedBytes).toBe(gbToBytes(5))
    expect(parsed.limitBytes).toBe(gbToBytes(1))
    // 「未知不等于空闲」在这里同样成立：本账号吃满必须如实回给探测者
    const raw = JSON.parse(peerSnapshot({ ...status, localId: 'main' } as never)) as Record<string, unknown>
    expect(raw.drained).toBe(true)
    expect(raw.active).toBe('peer')
  })

  it('坏负载一律归一为 ok:false', () => {
    for (const bad of ['', 'not json', '[]', '{}', '{"used":"x"}', '{"used":null}']) {
      expect(parsePeerSnapshot(bad).ok).toBe(false)
    }
  })
})

describe('订阅 TTL', () => {
  it('常态一天，切换或接近吃满压到 5 分钟', () => {
    const roomy = poolStatus(parseAccounts('主号=100'), new Map([['主号', gbToBytes(10)]]), { now: DAY })
    expect(subscriptionTtl(roomy)).toBe(86_400)
    const near = poolStatus(parseAccounts('主号=100'), new Map([['主号', gbToBytes(93)]]), { now: DAY })
    expect(subscriptionTtl(near)).toBe(300)
    expect(subscriptionTtl(roomy, true)).toBe(300)
  })
})

describe('snapshotQuota 与 failoverTarget（运行时）', () => {
  it('本账号用量含未落盘部分', async () => {
    clearQuotaCaches()
    resetQuotaLedger()
    const store = new MemoryStore()
    const config = cfg({ dailyGB: 1, accountsRaw: '主号=1', failoverEnabled: false })
    creditTraffic(600 * 1024 * 1024)
    const st = await snapshotQuota(store, config, env, { now: DAY })
    expect(st.localId).toBe('主号')
    expect(st.rows[0]!.usedBytes).toBeGreaterThanOrEqual(600 * 1024 * 1024)
    expect(st.exhausted).toBe(false)
    expect(st.localDrained).toBe(false)
    expect(st.failoverReady).toBe(0)
    expect(failoverTarget(st)).toBeNull()
  })

  it('未开启 failover 时绝不跳转', async () => {
    clearQuotaCaches()
    resetQuotaLedger()
    const store = new MemoryStore()
    const config = cfg({ dailyGB: 1, accountsRaw: '主号=1 | 备用=50:https://b.example.com', failoverEnabled: false })
    await store.put(`${LEDGER_PREFIX}${dayKey(DAY)}:主号`, String(gbToBytes(9)))
    const st = await snapshotQuota(store, config, env, { now: DAY, probe: async () => JSON.stringify({ v: 1, day: dayKey(DAY), used: 0, limit: gbToBytes(50) }) })
    // env 里没有 QUOTA_PROBE_TOKEN → 完全不调用 probe，对端记为「未知」
    expect(failoverTarget(st)).toBeNull()
  })

  it('本账号吃满且备用探测健康 → 跳到备用', async () => {
    clearQuotaCaches()
    resetQuotaLedger()
    const store = new MemoryStore()
    const config = cfg({ dailyGB: 1, accountsRaw: '主号=1 | 备用=50:https://b.example.com', failoverEnabled: true })
    const day = dayKey(DAY)
    await store.put(`${LEDGER_PREFIX}${day}:主号`, String(gbToBytes(9)))
    let probed = ''
    const st = await snapshotQuota(store, config, probeEnv, {
      now: DAY,
      probe: async (url) => {
        probed = url
        return JSON.stringify({ v: 1, day, used: gbToBytes(2), limit: gbToBytes(50) })
      },
    })
    expect(probed).toBe('https://b.example.com/__quota?token=sekret')
    expect(st.localDrained).toBe(true)
    expect(st.failoverReady).toBe(1)
    expect(failoverTarget(st)).toBe('https://b.example.com')
  })

  it('备用探测失败 → 不跳转（未知不等于空闲）', async () => {
    clearQuotaCaches()
    resetQuotaLedger()
    const store = new MemoryStore()
    const config = cfg({ dailyGB: 1, accountsRaw: '主号=1 | 备用=50:https://b.example.com', failoverEnabled: true })
    await store.put(`${LEDGER_PREFIX}${dayKey(DAY)}:主号`, String(gbToBytes(9)))
    const st = await snapshotQuota(store, config, probeEnv, { now: DAY, probe: async () => null })
    expect(st.localDrained).toBe(true)
    expect(failoverTarget(st)).toBeNull()
  })

  it('本账号即池子里没有 baseUrl 的那一项', async () => {
    const pool = parseAccounts('主号=10 | 备用=10:https://b.example.com')
    expect(localAccountId(pool)).toBe('主号')
    expect(localAccountId(parseAccounts('全是=10:https://x.example.com'))).toBe('self')
  })

  it('粘性账号写 KV 后立刻生效', async () => {
    const store = new MemoryStore()
    const { setStickyAccount } = await import('../src/quota-runtime')
    await setStickyAccount(store, '备用二', DAY)
    const raw = await store.get(ACTIVE_KEY)
    expect(JSON.parse(raw ?? '{}')).toEqual({ day: '2026-05-20', id: '备用二' })
  })
})
