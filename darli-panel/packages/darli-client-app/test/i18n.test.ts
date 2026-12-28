/**
 * نگهبانِ رابط فارسی اپ کلاینت.
 *
 * متن‌های این اپ مستقیم به کاربر ایرانی نشان داده می‌شود، پس نباید هیچ
 * کاراکتر شرق‌آسیایی در آن‌ها بماند؛ و هیچ‌جای رابط هم نباید واژهٔ «رایگان» یا
 * واژه‌های فروش/خرید دیده شود (محصول، ابزار اپراتور است نه فروشگاه).
 *
 * این تست عمداً فایل‌ها را از روی دیسک می‌خواند — چون رابط HTML/JS است و در
 * باندل worker نمی‌رود، پس هیچ جای دیگری نمی‌تواند این تضمین را بدهد.
 */
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { describe, expect, it } from 'vitest'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const FILES = ['public/index.html', 'public/app.js', 'public/styles.css', 'src/server.mjs', 'package.json']
const CJK = /[\u3400-\u9fff\u3000-\u303f\uf900-\ufaff\uff00-\uffef\uac00-\ud7af]/
const SALES = /(رایگان|آزادِ کاملاً|فروش|خرید|قیمت|پلن|بستهٔ|تخفیف|سفارش|درگاه)/

describe('رابط کاربری اپ کلاینت', () => {
  it('هیچ فایل رابطی کاراکتر شرق‌آسیایی ندارد', () => {
    for (const file of FILES) {
      const text = readFileSync(resolve(ROOT, file), 'utf8')
      const lines = text.split('\n')
      const hits = lines.map((line, i) => (CJK.test(line) ? `${file}:${i + 1}` : '')).filter(Boolean)
      expect(hits, `کاراکتر چینی در ${file}`).toEqual([])
    }
  })

  it('متن‌های قابل‌مشاهده واژهٔ فروش یا «رایگان» ندارند', () => {
    for (const file of ['public/index.html', 'public/app.js', 'src/server.mjs']) {
      const text = readFileSync(resolve(ROOT, file), 'utf8')
      const hits = text.split('\n').map((l) => l.trim()).filter((l) => SALES.test(l))
      expect(hits, `واژهٔ فروش در ${file}`).toEqual([])
    }
  })

  it('صفحه فارسی و راست‌به‌چپ است', () => {
    const html = readFileSync(resolve(ROOT, 'public/index.html'), 'utf8')
    expect(html).toContain('lang="fa"')
    expect(html).toContain('dir="rtl"')
    // فونت‌ها نباید stack چینی داشته باشند
    const css = readFileSync(resolve(ROOT, 'public/styles.css'), 'utf8')
    expect(css).not.toMatch(/PingFang|Microsoft YaHei|Heiti/i)
  })
})
