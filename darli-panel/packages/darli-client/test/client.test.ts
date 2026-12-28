/**
 * Darli Client — گره‌گشایی اشتراک، خواندن سهمیه، و سیاست جابه‌جایی.
 *
 * هیچ تستی شبکه نمی‌زند: fetch و probe تزریقی‌اند.
 */
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'

import { parseLink, parseSubscription, decodeSubscription, describeNode } from '../src/nodes.js'
import { isDrained, nextCheckMs, parseUserinfo, remainingRatio, selectPanel, usageFromProbe, formatBytes } from '../src/quota.js'
import { loadState, markSwitch, normalizeState, removePanel, saveState, upsertPanel } from '../src/state.js'
import { fetchSubscription, mergeUsage, subscriptionUrl } from '../src/http.js'

const VLESS =
  'vless://11111111-2222-3333-4444-555555555555@104.16.1.1:443?encryption=none&security=reality&sni=www.cloudflare.com&fp=chrome&pbk=PubKey&sid=abcd&type=xhttp&mode=packet-up&path=/xhttp/session&host=cf.example.com#%D9%85%D8%B1%DA%A9%D8%B2%20%E2%91%A0'

describe('گره‌گشایی اشتراک', () => {
  it('پیوند vless با پارامترهای واقعی و نام فارسی رمزگشایی‌شده', () => {
    const node = parseLink(VLESS)
    expect(node).not.toBeNull()
    expect(node!.protocol).toBe('vless')
    expect(node!.server).toBe('104.16.1.1')
    expect(node!.port).toBe(443)
    expect(node!.credential).toBe('11111111-2222-3333-4444-555555555555')
    expect(node!.network).toBe('xhttp')
    expect(node!.path).toBe('/xhttp/session')
    expect(node!.host).toBe('cf.example.com')
    expect(node!.sni).toBe('www.cloudflare.com')
    expect(node!.security).toBe('reality')
    expect(node!.name).toBe('مرکز ①')
    // reality keys survive; a future kernel type still round-trips
    expect(node!.extra.pbk).toBe('PubKey')
    expect(node!.extra.sid).toBe('abcd')
    expect(describeNode(node!)).toContain('xhttp')
  })

  it('trojan و IPv6 درون کروشه', () => {
    const node = parseLink('trojan://pw@secret@[2606:4700::6810:1234]:8443?type=ws&path=/trojan&sni=a.example.com#node-6')
    expect(node!.protocol).toBe('trojan')
    expect(node!.server).toBe('2606:4700::6810:1234')
    expect(node!.port).toBe(8443)
    expect(node!.credential).toBe('pw@secret')
    expect(node!.name).toBe('node-6')
  })

  it('خطوط نامعتبر نادیده گرفته می‌شوند و تکراری حذف می‌شود', () => {
    const payload = [VLESS, 'not-a-link', '', 'https://example.com/x', VLESS].join('\n')
    expect(parseSubscription(payload)).toHaveLength(1)
  })

  it('بدنهٔ base64 تشخیص داده می‌شود و متن معمولی نه', () => {
    const b64 = Buffer.from([VLESS, 'trojan://p@h:443#t'].join('\n')).toString('base64')
    expect(parseSubscription(b64)).toHaveLength(2)
    expect(decodeSubscription('hello there friend')).toBe('hello there friend')
  })

  it('قالب Clash proxies هم خوانده می‌شود', () => {
    const yaml = [
      'proxies:',
      '  - name: 🇩🇪 Frankfut',
      '    type: vless',
      '    server: 1.2.3.4',
      '    port: 443',
      '    uuid: 11111111-2222-3333-4444-555555555555',
      '    tls: true',
      '    servername: www.cloudflare.com',
      '    network: ws',
      '    ws-opts:',
      '      path: /vless',
      '  - name: بی‌نام',
      '    type: ss',
      '',
    ].join('\n')
    const nodes = parseSubscription(yaml)
    expect(nodes).toHaveLength(1)
    expect(nodes[0]!.name).toContain('Frankfut')
    expect(nodes[0]!.protocol).toBe('vless')
    expect(nodes[0]!.network).toBe('ws')
  })
})

describe('خواندن سهمیه', () => {
  it('هدر Subscription-Userinfo', () => {
    const u = parseUserinfo('upload=1073741824; download=2147483648; total=107374182400; expiry=1779148800')
    expect(u.usedBytes).toBe(2147483648) // max, not sum
    expect(u.limitBytes).toBe(107374182400)
    expect(u.expiry).toBe(1779148800)
    expect(parseUserinfo(null).limitBytes).toBe(0)
    expect(parseUserinfo('garbage').usedBytes).toBe(0)
  })

  it('پاسخ /__quota', () => {
    const ok = usageFromProbe({ v: 1, day: 'x', used: 100, limit: 1000, reset: 120 }, 'p1')
    expect(ok.unknown).toBe(false)
    expect(ok.usedBytes).toBe(100)
    expect(ok.secondsToReset).toBe(120)
    expect(usageFromProbe({}, 'p1').unknown).toBe(true)
    expect(usageFromProbe(null, 'p1').error).toBe('bad-payload')
    expect(usageFromProbe({ used: 'x' }, 'p1').unknown).toBe(true)
  })

  it('ادغام دو منبع: پاسخ /__quota بر هدر اولویت دارد', () => {
    const probe = usageFromProbe({ used: 500, limit: 1000 }, 'p1')
    const merged = mergeUsage(probe, {
      body: '',
      redirectedTo: null,
      userinfo: { usedBytes: 1, limitBytes: 2, expiry: 3 },
      activeAccount: 'a1',
      secondsToReset: 9,
      status: 200,
    }, 'p1')
    expect(merged.usedBytes).toBe(500)
    expect(merged.activeAccount).toBe('a1')
    // probe نامشخص → هدتر کار می‌کند
    const fallback = mergeUsage(usageFromProbe(null, 'p1'), {
      body: '',
      redirectedTo: null,
      userinfo: { usedBytes: 7, limitBytes: 8, expiry: 9 },
      activeAccount: null,
      secondsToReset: null,
      status: 200,
    }, 'p1')
    expect(fallback.usedBytes).toBe(7)
    expect(fallback.limitBytes).toBe(8)
    // هیچ‌کدام → نامشخص، نه «صفر مصرف»
    const none = mergeUsage(null, null, 'p1')
    expect(none.unknown).toBe(true)
  })
})

describe('سیاست جابه‌جایی پنل', () => {
  const panels = [
    { name: 'اول', url: 'https://a.example.com', token: 't1' },
    { name: 'دوم', url: 'https://b.example.com', token: 't2', probeToken: 'sekret' },
    { name: 'سوم', url: 'https://c.example.com', token: 't3' },
  ]
  const mk = (used: number, limit = 1000) => ({ name: 'x', usedBytes: used, limitBytes: limit, expiry: 0, unknown: false })

  it('تا وقتی پنل فعلی پر نشده عوض نمی‌شود', () => {
    const usage = { اول: mk(10), دوم: mk(0), سوم: mk(0) }
    expect(selectPanel({ panels, current: 'اول' }, usage)).toMatchObject({ name: 'اول', reason: 'sticky' })
  })

  it('با پر شدن، اولین پنل سالم انتخاب می‌شود', () => {
    const usage = { اول: mk(1001), دوم: mk(0), سوم: mk(0) }
    expect(selectPanel({ panels, current: 'اول' }, usage)).toMatchObject({ name: 'دوم', reason: 'rotated' })
  })

  it('پنل نامشخص «پر» حساب نمی‌شود، اما «نامشخص» مانع انتخاب به‌عنوان جایگزین نیست', () => {
    const usage = { اول: mk(1001), دوم: { ...mk(0), unknown: true }, سوم: mk(50) }
    expect(selectPanel({ panels, current: 'اول' }, usage).name).toBe('دوم')
  })

  it('همه پر → همان فعلی با هشدار allDrained', () => {
    const usage = { اول: mk(2000), دوم: mk(2000), سوم: mk(2000) }
    const r = selectPanel({ panels, current: 'دوم' }, usage)
    expect(r).toMatchObject({ name: 'دوم', allDrained: true, reason: 'fallback' })
  })

  it('سقف نامحدود همیشه سالم است و بهترین رتبه را دارد', () => {
    const unlimited = { name: 'x', usedBytes: 9999, limitBytes: 0, expiry: 0, unknown: false }
    expect(isDrained(unlimited)).toBe(false)
    expect(remainingRatio(unlimited)).toBe(Infinity)
    expect(remainingRatio(mk(250))).toBeCloseTo(0.75, 3)
  })

  it('فاصلهٔ بازرسی با مصرف نزدیک به سقف کم می‌شود', () => {
    expect(nextCheckMs(mk(10))).toBe(30 * 60_000)
    expect(nextCheckMs(mk(800))).toBe(10 * 60_000)
    expect(nextCheckMs(mk(950))).toBe(2 * 60_000)
    expect(nextCheckMs(mk(2000))).toBe(60_000)
    expect(nextCheckMs(undefined)).toBe(15 * 60_000)
    expect(formatBytes(1073741824)).toBe('1.0 GB')
    expect(formatBytes(0)).toBe('0 B')
  })
})

describe('فایل وضعیت', () => {
  let dir = ''
  beforeEach(() => {
    dir = mkdtempSync(join(tmpdir(), 'darli-state-'))
  })
  afterEach(() => {
    rmSync(dir, { recursive: true, force: true })
  })

  it('نبود فایل = وضعیت خالی، نه خطا', () => {
    expect(loadState(join(dir, 'missing.json'))).toMatchObject({ panels: [], current: null })
  })

  it('JSON خراب با خطای خوانا رد می‌شود (نه بازنویسی پنل‌ها)', () => {
    saveState(upsertPanel(loadState(join(dir, 'c.json')), { name: 'p', url: 'https://p.example.com', token: 't' }), join(dir, 'c.json'))
    const path = join(dir, 'broken.json')
    saveState(loadState(path), path)
    const { writeFileSync } = require('node:fs') as typeof import('node:fs')
    writeFileSync(path, '{oops', 'utf8')
    expect(() => loadState(path)).toThrowError(/not valid JSON/)
  })

  it('ذخیره/بازخوانی اتمیک است و پنل‌های بی‌اعتبار حذف می‌شوند', () => {
    const path = join(dir, 's.json')
    let state = loadState(path)
    state = upsertPanel(state, { name: 'اول', url: 'https://a.example.com/', token: 't1', probeToken: 'sekret' })
    state = upsertPanel(state, { name: 'اول', url: 'https://a2.example.com', token: 't2' })
    saveState(state, path)
    const raw = JSON.parse(readFileSync(path, 'utf8'))
    expect(raw.version).toBe(1)
    expect(raw.panels).toHaveLength(1)
    expect(raw.panels[0].url).toBe('https://a2.example.com')
    // بی‌اعتبارها در بارگذاری حذف می‌شوند
    const dirty = normalizeState({
      panels: [{ name: 'bad', url: 'ftp://x', token: '' }, { name: 'ok', url: 'https://ok.example.com', token: 't' }],
      current: 'bad',
    })
    expect(dirty.panels.map((p) => p.name)).toEqual(['ok'])
    expect(dirty.current).toBeNull()
  })

  it('حذف پنل فعال، فعالیت را به بعدی می‌دهد', () => {
    let state = loadState(join(dir, 'x.json'))
    state = upsertPanel(state, { name: 'a', url: 'https://a.example.com', token: 't' })
    state = upsertPanel(state, { name: 'b', url: 'https://b.example.com', token: 't' })
    state = markSwitch(state, 'a')
    const after = removePanel(state, 'a')
    expect(after.current).toBe('b')
    expect(after.usage.a).toBeUndefined()
  })
})

describe('دریافت اشتراک', () => {
  function response(init: { status?: number; headers?: Record<string, string>; body?: string }): Response {
    return new Response(init.body ?? '', {
      status: init.status ?? 200,
      headers: init.headers ?? {},
    })
  }

  it('نشانی اشتراک از UUID /sub/<token> می‌سازد', () => {
    expect(subscriptionUrl({ name: 'p', url: 'https://p.example.com/', token: '11111111-2222-3333-4444-555555555555' })).toBe(
      'https://p.example.com/sub/11111111-2222-3333-4444-555555555555'
    )
    // امضادار که `?` خودش را دارد → `&target=`؛ وگرنه آدرس خراب می‌شود
    // توکن امضادار که خودش کوئری دارد → `&target=` نه `?target=`
    expect(subscriptionUrl({ name: 'p', url: 'https://p.example.com', token: 'sig?x=1' }, 'clash')).toBe(
      'https://p.example.com/sub/sig?x=1&target=clash'
    )
    // کاربر می‌تواند کل لینک را هم در --token بچسباند
    expect(subscriptionUrl({ name: 'p', url: 'https://p.example.com', token: 'https://other.example.com/sub/zz?target=surge' })).toBe(
      'https://other.example.com/sub/zz?target=surge'
    )
  })

  it('هدرهای سهمیه خوانده می‌شوند', async () => {
    const res = await fetchSubscription({ name: 'p', url: 'https://p.example.com', token: 'u' }, {
      fetchImpl: async () =>
        response({
          headers: { 'subscription-userinfo': 'upload=1;download=2;total=8', 'darli-active-account': 'a1', 'darli-reset-in': '60' },
          body: Buffer.from(VLESS).toString('base64'),
        }),
    })
    expect(res.userinfo?.usedBytes).toBe(2)
    expect(res.activeAccount).toBe('a1')
    expect(res.secondsToReset).toBe(60)
    expect(res.redirectedTo).toBeNull()
  })

  it('پاسخ ۳۰۲ ثبت می‌شود و دنباله‌اش دانلود می‌شود', async () => {
    const calls: string[] = []
    const res = await fetchSubscription({ name: 'p', url: 'https://p.example.com', token: 'u' }, {
      fetchImpl: async (url: string) => {
        calls.push(String(url))
        if (calls.length === 1) {
          return response({ status: 302, headers: { location: 'https://peer.example.com/sub/u?target=base64' }, body: '' })
        }
        return response({ body: VLESS })
      },
    })
    expect(res.redirectedTo).toBe('https://peer.example.com/sub/u?target=base64')
    expect(calls[1]).toBe('https://peer.example.com/sub/u?target=base64')
    expect(parseSubscription(res.body)[0]!.server).toBe('104.16.1.1')
  })

  it('بدنهٔ خالی خطا می‌دهد (نه اشتراکِ تهی)', async () => {
    await expect(
      fetchSubscription({ name: 'p', url: 'https://p.example.com', token: 'u' }, { fetchImpl: async () => response({ body: '   ' }) })
    ).rejects.toThrowError(/empty/)
  })
})
