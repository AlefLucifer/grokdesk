/**
 * 配额 / 多账号池的面板接口与订阅侧行为。
 *
 * 守的是四条会被无声改坏的东西：
 *   1. `/api/v1/quota` 必须鉴权；
 *   2. 三个新字段（dailyGB / accountsRaw / failoverEnabled）必须能经
 *      **通用 /config 保存路径**往返，且坏 JSON 要在后端被拦下；
 *   3. 「本账号吃满 + 备用健康」时 `/sub` 必须 302 到备用订阅；
 *   4. 没设日预算时**绝不能**多发 `Subscription-Userinfo` —— 客户端读到
 *      0 值会在订阅卡片上显示「0 B / 0 B 1970/1/1」（上游注释里记过这条）。
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { handleApi, type ApiContext } from '../src/api'
import { DEFAULT_CONFIG, mergeConfig } from '../src/config'
import { createSession, SESSION_COOKIE } from '../src/auth'
import { routeControlPlane } from '../src/routes/control'
import { invalidateConfig, invalidateAuth } from '../src/routes/shared'
import { neutralPage } from '../src/ui/neutral'
import { clearQuotaCaches } from '../src/quota-runtime'
import { LEDGER_PREFIX, dayKey, gbToBytes } from '../src/quota'
import { MemoryStore, type Store } from '../src/store'
import type { Env, UserConfig } from '../src/types'

const UUID = '11111111-2222-3333-4444-555555555555'
const POOL = JSON.stringify([
  { name: 'main', dailyGB: 1 },
  { name: 'peer', dailyGB: 50, baseUrl: 'https://peer.example.com' },
])

class MemStore implements Store {
  map = new Map<string, string>()
  async get(key: string): Promise<string | null> {
    return this.map.has(key) ? this.map.get(key)! : null
  }
  async put(key: string, value: string): Promise<void> {
    this.map.set(key, value)
  }
  async delete(key: string): Promise<void> {
    this.map.delete(key)
  }
  async list(prefix: string): Promise<string[]> {
    return [...this.map.keys()].filter((k) => k.startsWith(prefix))
  }
}

/** 控制面用的 KV 桩（routeControlPlane 直接吃 env.KV） */
class FakeKV {
  readonly map = new Map<string, string>()
  async get(key: string): Promise<string | null> {
    return this.map.get(key) ?? null
  }
  async put(key: string, value: string): Promise<void> {
    this.map.set(key, value)
  }
  async delete(key: string): Promise<void> {
    this.map.delete(key)
  }
  async list(options: { prefix?: string } = {}) {
    return {
      keys: [...this.map.keys()].filter((k) => k.startsWith(options.prefix ?? '')).map((name) => ({ name })),
      list_complete: true,
    }
  }
}

let store: MemStore
let config: UserConfig
let cookie = ''

beforeEach(async () => {
  store = new MemStore()
  config = mergeConfig(DEFAULT_CONFIG, {})
  store.map.set('CONFIG', JSON.stringify(config))
  cookie = `${SESSION_COOKIE}=${await createSession(store)}`
  invalidateConfig()
  invalidateAuth()
  clearQuotaCaches()
})

afterEach(() => {
  vi.unstubAllGlobals()
})

function ctx(): ApiContext {
  return {
    store,
    env: {} as never,
    config,
    auth: { panelPath: '/panel', sessionOk: true, generatedPassword: false } as never,
    onConfigChanged: () => undefined,
  }
}

async function apiGet(path: string, withCookie = true) {
  const res = await handleApi(
    new Request(`https://panel.example.com/api/v1${path}`, {
      headers: withCookie ? { Cookie: cookie } : {},
    }),
    new URL(`https://panel.example.com/api/v1${path}`),
    ctx()
  )
  return res!
}

async function putConfig(patch: Record<string, unknown>) {
  const res = await handleApi(
    new Request('https://panel.example.com/api/v1/config', {
      method: 'PUT',
      headers: { Cookie: cookie, 'Content-Type': 'application/json' },
      body: JSON.stringify({ config: patch }),
    }),
    new URL('https://panel.example.com/api/v1/config'),
    ctx()
  )
  return { status: res!.status, json: (await res!.json()) as Record<string, unknown> }
}

describe('/api/v1/quota', () => {
  it('未登录时不返回用量', async () => {
    const res = await apiGet('/quota', false)
    expect(res.status).toBe(401)
  })

  it('返回账号行与激活账号（单账号 = 主账号，不限额）', async () => {
    const res = await apiGet('/quota')
    expect(res.status).toBe(200)
    const body = (await res.json()) as Record<string, unknown>
    expect(body.ok).toBe(true)
    expect((body.rows as Array<Record<string, unknown>>).length).toBe(1)
    expect(body.activeId).toBe('self')
    expect(body.localDrained).toBe(false)
    expect(body.pooled).toBe(false)
  })

  it('手动轮转后激活账号改变', async () => {
    const saved = await putConfig({ accountsRaw: POOL })
    expect(saved.status).toBe(200)
    // 面板保存后会重新读取配置；这里同步 ctx 的 config，避免拿旧快照查池子
    config = mergeConfig(config, { accountsRaw: POOL })
    const res = await handleApi(
      new Request('https://panel.example.com/api/v1/quota/rotate', {
        method: 'POST',
        headers: { Cookie: cookie, 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: 'peer' }),
      }),
      new URL('https://panel.example.com/api/v1/quota/rotate'),
      ctx()
    )
    expect(res!.status).toBe(200)
    const after = (await (await apiGet('/quota')).json()) as Record<string, unknown>
    expect(after.activeId).toBe('peer')
    expect(after.pooled).toBe(true)
  })

  it('轮转到不在池子里的账号要报错', async () => {
    const res = await handleApi(
      new Request('https://panel.example.com/api/v1/quota/rotate', {
        method: 'POST',
        headers: { Cookie: cookie, 'Content-Type': 'application/json' },
        body: JSON.stringify({ id: 'ghost' }),
      }),
      new URL('https://panel.example.com/api/v1/quota/rotate'),
      ctx()
    )
    expect(res!.status).toBe(400)
  })
})

describe('配额字段走通用保存路径', () => {
  it('三字段能往返', async () => {
    const r = await putConfig({ dailyGB: 120, failoverEnabled: true, accountsRaw: POOL })
    expect(r.status).toBe(200)
    const saved = r.json.config as Record<string, unknown>
    expect(saved.dailyGB).toBe(120)
    expect(saved.failoverEnabled).toBe(true)
    expect(String(saved.accountsRaw)).toContain('peer.example.com')
  })

  it('坏 JSON 的 accountsRaw 在保存前就被拦下', async () => {
    const r = await putConfig({ accountsRaw: '[{name:"x"}]' })
    expect(r.status).toBe(400)
    expect(String(r.json.error ?? '')).toContain('accountsRaw')
  })

  it('超出 12 个账号被拒', async () => {
    const many = JSON.stringify(
      Array.from({ length: 13 }, (_, i) => ({ name: `n${i}`, dailyGB: 10 }))
    )
    const r = await putConfig({ accountsRaw: many })
    expect(r.status).toBe(400)
  })

  it('dailyGB 超范围被拒', async () => {
    const r = await putConfig({ dailyGB: 1e9 })
    expect(r.status).toBe(400)
  })
})

describe('订阅侧的配额行为', () => {
  function envWith(kv: FakeKV, over: Record<string, unknown> = {}): Env {
    return { KV: kv, UUID, ...over } as unknown as Env
  }

  async function callSub(env: Env, path = `/sub/${UUID}`) {
    return (await routeControlPlane(new Request(`https://panel.example.com${path}`), env)) ?? neutralPage(200)
  }

  it('没有日预算时不发 Subscription-Userinfo（旧行为不变）', async () => {
    const kv = new FakeKV()
    const res = await callSub(envWith(kv))
    expect(res.status).toBe(200)
    expect(res.headers.get('Subscription-Userinfo')).toBeNull()
    expect(res.headers.get('Darli-Active-Account')).toBe('self')
  })

  it('设了日预算时下发真实用量与重置时间', async () => {
    const kv = new FakeKV()
    const res = await callSub(envWith(kv, { DAILY_GB: '100' }))
    const info = res.headers.get('Subscription-Userinfo')
    expect(info).not.toBeNull()
    expect(info).toMatch(/total=107374182400/)
    expect(info).toMatch(/expiry=\d{9,}/)
    expect(Number(res.headers.get('Darli-Reset-In'))).toBeGreaterThan(0)
  })

  it('本账号吃满且备用探测健康 → 302 到备用订阅（保留查询串）', async () => {
    const kv = new FakeKV()
    const env = envWith(kv, {
      DARLI_ACCOUNTS: POOL,
      QUOTA_PROBE_TOKEN: 'sekret',
      FAILVER: undefined,
    })
    // 用 env 开 failover（面板里是同一个开关）
    ;(env as Record<string, unknown>).FAILOVER_ENABLED = 'true'
    await kv.put(`${LEDGER_PREFIX}${dayKey()}:main`, String(gbToBytes(9)))
    const fetchMock = vi.fn(async (url: string) => ({
      ok: true,
      text: async () => JSON.stringify({ v: 1, day: dayKey(), used: gbToBytes(3), limit: gbToBytes(50) }),
      json: async () => ({}),
      headers: new Headers(),
      // eslint-disable-next-line @typescript-eslint/no-explicit-any
    }) as any)
    vi.stubGlobal('fetch', fetchMock)
    const res = await callSub(env, `/sub/${UUID}?target=clash`)
    expect(res.status).toBe(302)
    expect(res.headers.get('Location')).toBe(`https://peer.example.com/sub/${UUID}?target=clash`)
    expect(fetchMock).toHaveBeenCalledWith(
      expect.stringContaining('https://peer.example.com/__quota?token=sekret'),
      expect.anything()
    )
  })

  it('备用探测失败时不跳转（未知不等于空闲）', async () => {
    const kv = new FakeKV()
    const env = envWith(kv, { DARLI_ACCOUNTS: POOL, QUOTA_PROBE_TOKEN: 'sekret' })
    ;(env as Record<string, unknown>).FAILOVER_ENABLED = 'true'
    await kv.put(`${LEDGER_PREFIX}${dayKey()}:main`, String(gbToBytes(9)))
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new Error('down')
      })
    )
    const res = await callSub(env)
    expect(res.status).toBe(200)
  })

  it('开关未开时即使吃满也不跳转', async () => {
    const kv = new FakeKV()
    const env = envWith(kv, { DARLI_ACCOUNTS: POOL, QUOTA_PROBE_TOKEN: 'sekret' })
    await kv.put(`${LEDGER_PREFIX}${dayKey()}:main`, String(gbToBytes(9)))
    vi.stubGlobal('fetch', vi.fn(async () => ({
      ok: true,
      text: async () => JSON.stringify({ v: 1, day: dayKey(), used: 0, limit: gbToBytes(50) }),
    })))
    const res = await callSub(env)
    expect(res.status).toBe(200)
  })
})
