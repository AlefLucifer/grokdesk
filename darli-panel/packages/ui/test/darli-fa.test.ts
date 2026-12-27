/**
 * دارلی — the desktop/web UI keeps upstream's Chinese renderer untouched and translates at the
 * DOM edge (`src/darli-fa.js`). That is only safe while the overlay is actually wired in and its
 * dictionary still covers the navigation. These tests fail loudly if an upstream merge drops the
 * script tag or renames a nav label out from under the dictionary.
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const html = readFileSync(resolve(__dirname, '../src/index.html'), 'utf8')
const overlay = readFileSync(resolve(__dirname, '../src/darli-fa.js'), 'utf8')
const build = readFileSync(resolve(__dirname, '../scripts/build.mjs'), 'utf-8')

describe('لایهٔ فارسی رابط دسکتاپ', () => {
  it('اسکریپت ترجمه پیش از renderer بارگذاری نمی‌شود و بعد از آن load می‌شود', () => {
    const atRenderer = html.indexOf('src="./renderer.js"')
    const atFa = html.indexOf('src="./darli-fa.js"')
    expect(atRenderer).toBeGreaterThan(0)
    expect(atFa).toBeGreaterThan(atRenderer)
    expect(html).toMatch(/darli-fa\.js" defer/)
  })

  it('جهت سند پیش از اولین نقاشی تنظیم می‌شود (بدون پرش چپ‌به‌راست)', () => {
    const head = html.slice(0, html.indexOf('</head>'))
    expect(head).toContain("localStorage.getItem('darli.lang')")
    expect(head).toContain("setAttribute('dir', 'rtl')")
  })

  it('اسکریپت سازنده، فایل لایه را هم به خروجی کپی می‌کند', () => {
    expect(build).toContain("copyFileSync(join(srcDir, 'darli-fa.js'), join(outDir, 'darli-fa.js'))")
  })

  it('برچسب‌های ناوبری اصلی در فرهنگ واژه‌ها هستند', () => {
    // the nav is the first thing a user sees; if upstream renames it, the dictionary must follow
    const nav = /<nav id="nav" class="tabs">([\s\S]*?)<\/nav>/.exec(html)
    expect(nav, 'nav#nav not found').not.toBeNull()
    const labels = [...(nav![1].match(/>([^<>]+)</g) || [])]
      .map((s) => s.slice(1, -1).trim())
      .filter((s) => /[\u4e00-\u9fff]/.test(s))
    expect(labels.length).toBeGreaterThan(3)
    const dict = /var FA = \{([\s\S]*?)\n  \};/.exec(overlay)
    expect(dict, 'FA dictionary not found').not.toBeNull()
    const missing = labels.filter((label) => !dict![1].includes(`"${label}"`))
    expect(missing).toEqual([])
  })

  it('متن‌های ناشناخته را خراب نمی‌کند (fallback = همان متن اصلی)', () => {
    // unknown text must fall through untranslated, and the original node value is remembered so
    // switching back to 中文 restores it instead of leaving Persian behind
    expect(overlay).toContain('return null;')
    expect(overlay).toContain('originals.set(node, node.nodeValue)')
    expect(overlay).toContain('originals.get(n)')
    expect(overlay).toMatch(/SKIP_TAGS\s*=\s*\{/)
    expect(overlay).not.toMatch(/node\.nodeValue = (''|"")/)
  })
})
