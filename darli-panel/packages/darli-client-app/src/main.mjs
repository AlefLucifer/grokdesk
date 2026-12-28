/**
 * دارلی کلاینت — بوت‌استرپ
 *
 * اپ هستهٔ اتصال را از `packages/darli-client/dist/core.js` import می‌کند و آن
 * فایل محصولِ esbuild است (روی دیسک نیست، ignore شده). پس اگر نبود، همین‌جا
 * یک‌بار ساخته می‌شود — دقیقاً مثل launcher پنل که اگر باندل worker نبود
 * می‌سازد. کاربر نباید برای دیدن رابط، سه فرمان اجرا کند.
 */
import { existsSync } from 'node:fs'
import { execFileSync } from 'node:child_process'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const CORE = resolve(HERE, '..', '..', 'darli-client', 'dist', 'core.js')
const BUILD = resolve(HERE, '..', '..', 'darli-client', 'scripts', 'build.mjs')

if (!existsSync(CORE)) {
  if (!existsSync(BUILD)) {
    console.error(`✗ هستهٔ کلاینت پیدا نشد (${CORE}) و اسکریپت ساخت هم نیست.`)
    process.exit(1)
  }
  console.log('• خروجی هسته نیست — در حال ساخت `packages/darli-client` …')
  execFileSync(process.execPath, [BUILD], { stdio: 'inherit' })
}

await import('./server.mjs')
