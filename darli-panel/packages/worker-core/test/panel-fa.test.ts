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
function loadFaMsg(): (s: string) => string {
  const block = /\/\* ===== Darli faMsg[\s\S]*?end Darli faMsg ===== \*\//.exec(html)
  if (!block) throw new Error('faMsg block missing from panel.html')
  const body = block[0].replace(/\/\*[\s\S]*?\*\//g, '')
  return new Function(`${body}; return faMsg;`)() as (s: string) => string
}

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
})
