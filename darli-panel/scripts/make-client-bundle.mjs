/**
 * دارلی — بسته‌بندی اپ کلاینت برای دانلود
 *
 * خروجی: `build/bundles/Darli-Client-<version>.tar.gz` و `.zip`
 *
 * نکتهٔ مهم: برخلاف پنل (که به workerd + wrangler نیاز دارد)، کلاینت فقط
 * ماژول‌های داخلی Node را مصرف می‌کند — پس باندلِ خروجی **بدون npm install**
 * اجرا می‌شود: نود ۲۰ یا بالاتر کافی است. دقیقاً به همین دلیل این فایل‌ها را
 * نمی‌توان با `npm pack` ساخت؛ باید درخت `packages/` حفظ شود چون اپ هسته را با
 * مسیر نسبی `../../darli-client/dist/core.js` import می‌کند.
 */
import { execFileSync } from 'node:child_process'
import { cpSync, mkdirSync, readFileSync, rmSync, statSync, writeFileSync, existsSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const version = JSON.parse(readFileSync(join(ROOT, 'packages/darli-client/package.json'), 'utf8')).version
const OUT = join(ROOT, 'build', 'bundles')
const STAGE = join(ROOT, 'build', 'stage', `darli-client-${version}`)

if (!existsSync(join(ROOT, 'packages/darli-client/dist/core.js'))) {
  console.log('• هسته ساخته نشده — در حال `node packages/darli-client/scripts/build.mjs` …')
  execFileSync(process.execPath, [join(ROOT, 'packages/darli-client/scripts/build.mjs')], { stdio: 'inherit' })
}

rmSync(STAGE, { recursive: true, force: true })
mkdirSync(STAGE, { recursive: true })

const copy = (from, to) => {
  const src = join(ROOT, from)
  if (!existsSync(src) || !statSync(src).isFile()) {
    throw new Error(`فایل لازم برای بسته پیدا نشد: ${from}`)
  }
  const dest = join(STAGE, to)
  mkdirSync(dirname(dest), { recursive: true })
  cpSync(src, dest)
}

// هستهٔ اتصال (کتابخانه + فرمان) و اپ گرافیکی
copy('packages/darli-client/package.json', 'packages/darli-client/package.json')
copy('packages/darli-client/dist/core.js', 'packages/darli-client/dist/core.js')
copy('packages/darli-client/dist/cli.js', 'packages/darli-client/dist/cli.js')
copy('packages/darli-client/README.md', 'packages/darli-client/README.md')
for (const file of ['package.json', 'README.md']) copy(`packages/darli-client-app/${file}`, `packages/darli-client-app/${file}`)
for (const file of ['main.mjs', 'server.mjs']) copy(`packages/darli-client-app/src/${file}`, `packages/darli-client-app/src/${file}`)
for (const file of ['index.html', 'app.js', 'styles.css']) copy(`packages/darli-client-app/public/${file}`, `packages/darli-client-app/public/${file}`)

// لانچرهای آماده — کاربر نباید مجبور باشد مسیرها را حفظ کند
const sh = `#!/usr/bin/env sh
# دارلی کلاینت — اجرا
set -e
cd "$(dirname "$0")"
if ! command -v node >/dev/null 2>&1; then
  echo "Node.js 20+ لازم است. از nodejs.org نصب کنید." >&2
  exit 1
fi
exec node packages/darli-client-app/src/main.mjs "$@"
`
writeFileSync(join(STAGE, 'darli-client.sh'), sh, { mode: 0o755 })
writeFileSync(
  join(STAGE, 'darli-client.cmd'),
  [
    '@echo off',
    'rem  Darli Client - Windows launcher',
    'cd /d "%~dp0"',
    'where node >nul 2>nul || (echo Node.js 20+ required & exit /b 1)',
    'node packages/darli-client-app/src/main.mjs %*',
    '',
  ].join('\r\n'),
  'utf8'
)
writeFileSync(join(STAGE, 'README-FA.md'), readme(version), 'utf8')

mkdirSync(OUT, { recursive: true })
const base = `Darli-Client-${version}`
for (const suffix of ['tar.gz', 'zip']) {
  const target = join(OUT, `${base}.${suffix}`)
  rmSync(target, { force: true })
  if (suffix === 'tar.gz') {
    execFileSync('tar', ['-czf', target, '-C', join(ROOT, 'build', 'stage'), `darli-client-${version}`], { stdio: 'inherit' })
  } else {
    execFileSync('zip', ['-rq', target, `darli-client-${version}`], { cwd: join(ROOT, 'build', 'stage'), stdio: 'inherit' })
  }
  console.log(`✓ ${target} (${(statSync(target).size / 1024).toFixed(1)} KiB)`)
}

/** متن داخل بسته — فارسی، بدون واژهٔ فروش، و با دستور واقعی اجرا */
function readme(v) {
  return `# دارلی — اپ کلاینت (بستهٔ آمادهٔ اجرا v${v})

این بسته هستهٔ اتصال دارلی به‌همراه رابط گرافیکی آن است. برای اجرا فقط
**Node.js نسخهٔ ۲۰ یا بالاتر** لازم است؛ نیازی به \`npm install\` ندارد.

## اجرا

- لینوکس / macOS: \`./darli-client.sh\`
- ویندوز: \`darli-client.cmd\`
- دستی: \`node packages/darli-client-app/src/main.mjs\`

سپس در مرورگر باز کنید: **http://127.0.0.1:8792**

رمز ورود پیش‌فرض \`darli-app\` است؛ با متغیر محیطی عوض می‌شود:

\`\`\`sh
DARLI_CLIENT_PASSWORD="رمز-شما" ./darli-client.sh --host 127.0.0.1 --port 8792
\`\`\`

## گزینه‌ها

| گزینه | پیش‌فرض | معنا |
| --- | --- | --- |
| \`--host\` | \`0.0.0.0\` | آدرس شنیدن رابط (برای استفادهٔ محلی \`127.0.0.1\`) |
| \`--port\` | \`8792\` | پورت رابط |
| \`DARLI_SOCKS_PORT\` | \`10789\` | پورت SOCKS5 که اپ باز می‌کند |
| \`DARLI_HTTP_PORT\` | \`11082\` | پورت پروکسی HTTP که اپ باز می‌کند |
| \`DARLI_HOME\` | \`~/.config/darli\` | جایی که پنل‌ها و سهمیه ذخیره می‌شوند |

## کار با اپ

1. **افزودن پنل**: نام + آدرس پنل + توکن اشتراک (همان UUID در لینک \`/sub/...\`)؛
   اختیاری: توکن سهمیه (معمولاً همان توکن).
2. یا **افزودن با لینک**: لینک‌های \`vless://\` / \`trojan://\` را خط‌به‌خط بچسبانید.
3. **وصل شدن** را بزنید. دو پروکسی محلی بالا می‌آید: SOCKS5 روی \`10789\` و
   HTTP روی \`11082\`. برنامه‌ها را روی همین‌ها بگذارید، یا از «تست سریع» برای
   فرستادن یک درخواست از دل تونل استفاده کنید.

## رابط فرمانی (همان هسته)

\`\`\`sh
node packages/darli-client/dist/cli.js add --name پنل-من --url https://panel.example --token <توکن> --probe <توکن-سهمیه>
node packages/darli-client/dist/cli.js refresh
node packages/darli-client/dist/cli.js connect --node 1 --socks 127.0.0.1:10789 --http 127.0.0.1:11082
\`\`\`

## نکات

- transports: فعلاً WebSocket (\`ws\`/\`wss\`). گرهٔ با transport یا پروتکل
  پشتیبانی‌نشده با پیام فارسی رد می‌شود.
- UDPAssist در SOCKS5 رد می‌شود (کد \`0x07\`)، چون دیتاپلین Cloudflare روی WS
  ترافیک UDP ندارد.
- نام گره‌ها اگر در اشتراک چینی باشد، در اپ به فارسی نمایش داده می‌شود.
`
}
