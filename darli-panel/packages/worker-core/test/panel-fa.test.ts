/**
 * دارلی — regression gate for the Persian layer of the Pages console.
 *
 * The console is translated by tools/darli-fa-panel.py (static strings) and
 * tools/darli-fa-messages.py (kernel messages). Both are reproducible scripts, which means a bad
 * upstream merge can silently undo them and the panel would still *work* — in Chinese. These tests
 * fail instead.
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const html = readFileSync(resolve(__dirname, '../src/ui/panel.html'), 'utf8')
const CJK = /[\u4e00-\u9fff]/

/** Pulls the generated faMsg layer out of the panel and evaluates it (no DOM needed). */
function loadFa(name: 'faMsg' | 'faLabel'): (s: string) => string {
  const block = /\/\* ===== Darli faMsg[\s\S]*?end Darli faMsg ===== \*\//.exec(html)
  if (!block) throw new Error('faMsg block missing from panel.html')
  const body = block[0].replace(/\/\*[\s\S]*?\*\//g, '')
  return new Function(`${body}; return ${name};`)() as (s: string) => string
}
const loadFaMsg = () => loadFa('faMsg')

describe('پنل فارسی', () => {
  it('برچسب دیدگاه راست‌به‌چپ و زبان فارسی روی ریشهٔ سند نشسته است', () => {
    expect(html).toMatch(/<html[^>]*lang="fa"[^>]*dir="rtl"/)
    expect(html).toContain('Vazirmatn')
    expect(html).toContain('پنل مدیریت دارلی')
  })

  it('لایهٔ CSS راست‌به‌چپ در فایل هست (حداقل ۲۰ قاعده)', () => {
    const rules = html.match(/html\[dir="rtl"\]/g) || []
    expect(rules.length).toBeGreaterThanOrEqual(20)
  })

  it('هیچ رشتهٔ قابل‌مشاهده‌ای چینی نمانده است', () => {
    // markup text nodes only — code comments are developer-facing and may keep upstream wording
    const visible = (html.replace(/<style[\s\S]*?<\/style>|<script[\s\S]*?<\/script>|<!--[\s\S]*?-->/g, '')
      .match(/>([^<>]+)</g) || []).map((s) => s.slice(1, -1))
    const chinese = visible.filter((s) => CJK.test(s) && s.trim())
    expect(chinese).toEqual([])
  })

  it('پیام‌های سرور پیش از نمایش ترجمه می‌شوند', () => {
    const faMsg = loadFaMsg()
    expect(faMsg('未登录或会话已过期')).toContain('نشست')
    expect(faMsg('密码错误')).toContain('رمز')
    expect(faMsg('接口不存在')).toContain('سرویس')
    // patterned message with an interpolated number
    expect(faMsg('SOCKS5 不支持的认证方式：0xff')).toContain('پشتیبانی نمی‌شود')
    // unknown text must survive untouched — never lose information to a bad match
    expect(faMsg('متن آزاد کاربر')).toBe('متن آزاد کاربر')
  })

  it('toast همان faMsg را مصرف می‌کند (اگر بالا تغییر کند این تست باید بشکند)', () => {
    expect(html).toMatch(/function toast\(msg, isErr\) \{[\s\S]{0,200}?t\.textContent = faMsg\(msg\);/)
  })

  it('برچسب‌های هسته (نام شهر/استخر) هنگام نمایش فارسی می‌شوند', () => {
    const faLabel = loadFa('faLabel')
    // coloLabel() output and scanner remarks both arrive from the kernel in Chinese
    expect(faLabel('香港 HKG')).toContain('هنگ‌کنگ')
    expect(faLabel('IPv4_SJC圣何塞_491_6.12')).toContain('سن‌خوزه')
    expect(faLabel('官方优选IP')).toContain('منتخب')
    // longest key wins: 优选域名 must not be half-eaten by 优选
    expect(faLabel('优选域名')).toBe('دامنه‌های منتخب')
    // ascii / already-persian input is untouched
    expect(faLabel('FRA Frankfurt DE')).toBe('FRA Frankfurt DE')
    expect(faLabel('نمای کلی')).toBe('نمای کلی')
    // the three render sites must actually use it, otherwise the table silently turns Chinese
    expect(html).toContain("esc(faLabel(n.coloLabel || n.colo || '-'))")
    expect(html).toContain('esc(faLabel(g.name))')
    expect(html).toContain('esc(faLabel(it[1]))')
  })
})

describe('تب سهمیه و استخر حساب‌ها', () => {
  it('دکمهٔ تب، بخش و فیلدهای سهمیه در پنل هست', () => {
    expect(html).toContain('data-tab="quota"')
    expect(html).toContain('id="tab-quota"')
    for (const id of ['cfgDailyGB', 'cfgAccounts', 'cfgFailoverOn', 'quotaTable', 'quotaBar', 'btnSaveQuota']) {
      expect(html).toContain(`id="${id}"`)
    }
  })

  it('سوییچ تب، سهمیه را دوباره از سرور می‌خواند', () => {
    // a stale quota readout is worse than none: the operator decides to add capacity from it
    expect(html).toMatch(/if \(tab === 'quota'\) loadQuota\(\);/)
    expect(html).toContain("api('/api/v1/quota')")
    expect(html).toContain("'/api/v1/quota/rotate'")
    // نمای کلی هم باید ردیف سهمیه داشته باشد (اپراتور بدون باز کردن تب بفهمد چقدر مانده)
    expect(html).toContain('function quotaSummaryText()')
    expect(html).toContain("items.push(['مصرف امروز حساب (سهمیهٔ روزانه) ', quotaText])")
    // saved through the normal config endpoint (so server-side validation still applies)
    expect(html).toMatch(/var QUOTA_FIELDS = \[\s*\{ key: 'dailyGB'/)
    expect(html).toContain('saveConfig(patch,')
  })
})
