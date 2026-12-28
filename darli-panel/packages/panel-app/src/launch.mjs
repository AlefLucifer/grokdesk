#!/usr/bin/env node
/**
 * دارلی — پنل به‌شکل اپلیکیشن محلی
 *
 * چیزی که این اسکریپت انجام می‌دهد «شبیه‌سازی» نیست: همان `dist/control.js` و
 * `dist/dataplane.js` را که روی Cloudflare می‌روند، روی **workerd** (رانتایم رسمی
 * Workers، از طریق `wrangler dev --local`) اجرا می‌کند. یعنی همان کد، همان رفتار،
 * فقط روی کامپیوتر خودت.
 *
 *   node packages/panel-app/src/launch.mjs              # پنل: http://127.0.0.1:8787/panel
 *   PORT=9000 DARLI_PASSWORD=xxxx node packages/panel-app/src/launch.mjs
 *   node packages/panel-app/src/launch.mjs --only control
 *
 * تفاوتش با `tools/darli-preview-server.mjs`:
 *   1. آن یک آداپتور Node است و وضعیتش با بسته‌شدن پروسه از بین می‌رود؛ اینجا KV محلی روی دیسک
 *      ذخیره می‌شود (`.state/`)، پس تنظیمات و سهمیهٔ روزانه بین دفعه‌ها می‌مانند.
 *   2. **دیتاپلین هم بالا می‌آید**، پس گره‌ها واقعاً وصل می‌شوند (پروکسی که با
 *      `darli connect` ساخته می‌شود از همین‌جا عبور می‌کند).
 *   3. UUID / رمز Trojan / رمز پنل یک‌بار ساخته و در `.state/identity.json`
 *      نگه داشته می‌شوند، پس لینک اشتراک با هر بار اجرا عوض نمی‌شود.
 */
import { spawn } from 'node:child_process'
import { randomBytes, randomUUID } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const here = path.dirname(fileURLToPath(import.meta.url))
const pkgRoot = path.resolve(here, '..')
const repoRoot = path.resolve(pkgRoot, '../..')
const stateDir = path.join(pkgRoot, '.state')
const args = process.argv.slice(2)
const only = argValue('--only') ?? 'both'

const CONTROL_PORT = Number(process.env.PORT || 8787)
const DATA_PORT = Number(process.env.DARLI_DATA_PORT || 8786)
const BIND = process.env.HOST || '127.0.0.1'
/** دامنه‌ای که گره‌ها به آن وصل می‌شوند (روی ماشین خودت 127.0.0.1 درست است). */
const NODE_HOST = process.env.DARLI_NODE_HOST || '127.0.0.1'
const COMPAT_DATE = process.env.DARLI_COMPAT_DATE || '2026-12-01'

const WRANGLER = path.join(repoRoot, 'node_modules/wrangler/bin/wrangler.js')
const CONTROL_ENTRY = path.join(repoRoot, 'packages/worker-core/dist/control.js')
const DATA_ENTRY = path.join(repoRoot, 'packages/worker-core/dist/dataplane.js')

function argValue(flag) {
  const i = args.indexOf(flag)
  if (i >= 0 && args[i + 1]) return args[i + 1]
  const eq = args.find((a) => a.startsWith(`${flag}=`))
  return eq ? eq.slice(flag.length + 1) : null
}

function fatal(text) {
  console.error(`\n✗ ${text}\n`)
  process.exit(1)
}

/** رمز/ شناسه‌های پایدار: یک‌بار ساخته می‌شوند تا لینک اشتراک ثابت بماند. */
function identity() {
  const file = path.join(stateDir, 'identity.json')
  if (existsSync(file)) {
    try {
      const saved = JSON.parse(readFileSync(file, 'utf8'))
      if (saved.uuid && saved.trojanPassword && saved.panelPassword) return saved
    } catch {
      /* فایل خراب → از نو می‌سازیم */
    }
  }
  const fresh = {
    uuid: process.env.DARLI_UUID || randomUUID(),
    trojanPassword: process.env.DARLI_TROJAN_PASSWORD || randomBytes(12).toString('hex'),
    // رمز پنل از env احترام می‌گیرد؛ وگرنه تصادفی و فقط یک‌بار چاپ می‌شود
    panelPassword: process.env.DARLI_PASSWORD || randomBytes(9).toString('base64url'),
  }
  mkdirSync(stateDir, { recursive: true })
  writeFileSync(file, JSON.stringify(fresh, null, 2))
  return fresh
}

function wranglerConfig({ name, entry, id, vars }) {
  const file = path.join(stateDir, `wrangler.${name}.json`)
  writeFileSync(
    file,
    JSON.stringify(
      {
        name,
        main: entry,
        compatibility_date: COMPAT_DATE,
        kv_namespaces: [{ binding: 'KV', id }],
        vars,
      },
      null,
      2
    )
  )
  return file
}

/** متغیرهای سهمیه فقط وقتی پاس می‌دهند که کاربر ست کرده باشد (وگرنه بی‌سقف). */
function quotaVars() {
  const out = {}
  for (const key of ['DAILY_GB', 'QUOTA_PROBE_TOKEN', 'FAILOVER_ENABLED', 'DARLI_ACCOUNTS', 'OFFICIAL_IP_COUNT', 'SUB_VARIANTS']) {
    if (process.env[key]) out[key] = process.env[key]
  }
  return out
}

function ensureBuild() {
  if (existsSync(CONTROL_ENTRY) && existsSync(DATA_ENTRY)) return
  console.log('• خروجی بیلد نیست — در حال `npm run build -w @darli/worker-core` …')
  const npmCli = path.join(repoRoot, 'node_modules/npm/bin/npm-cli.js')
  const argv = existsSync(npmCli)
    ? [npmCli, 'run', 'build', '-w', '@darli/worker-core']
    : ['run', 'build', '-w', '@darli/worker-core']
  const r = existsSync(npmCli)
    ? spawn(process.execPath, argv, { cwd: repoRoot, stdio: 'inherit', env: process.env })
    : spawn(process.platform === 'win32' ? 'npm.cmd' : 'npm', argv.slice(1), { cwd: repoRoot, stdio: 'inherit', env: process.env })
  return new Promise((resolve, reject) => {
    r.on('exit', (code) => (code === 0 ? resolve() : reject(new Error(`build failed: ${code}`))))
    r.on('error', reject)
  })
}

function start({ label, config, port, inspectorPort }) {
  const child = spawn(
    process.execPath,
    [
      WRANGLER,
      'dev',
      '--local',
      '--config',
      config,
      '--ip',
      BIND,
      '--port',
      String(port),
      // دو pروسهٔ wrangler روی یک ماشین، inspector پیش‌فرض (9229) را می‌ربایند و
      // دومی با «Address already in use» می‌میرد؛ پس هر کدام پورت خودشان.
      '--inspector-port',
      String(inspectorPort),
      '--persist-to',
      path.join(stateDir, 'kv'),
      '--log-level',
      'warn',
    ],
    { cwd: pkgRoot, env: process.env, stdio: ['ignore', 'pipe', 'pipe'] }
  )
  let buffer = ''
  const ready = new Promise((resolve) => {
    const onData = (chunk) => {
      const text = chunk.toString()
      buffer += text
      process.stdout.write(`[${label}] ${text}`)
      if (/Ready on http/i.test(text)) resolve()
    }
    child.stdout.on('data', onData)
    child.stderr.on('data', onData)
  })
  child.on('exit', (code) => {
    if (code !== 0 && code !== null) console.error(`[${label}] با کد ${code} بسته شد`)
  })
  return { child, ready }
}

async function main() {
  if (!existsSync(WRANGLER)) fatal(`wrangler پیدا نشد (${WRANGLER}). اول `+'`npm install`')
  await ensureBuild()
  mkdirSync(stateDir, { recursive: true })

  const id = identity()
  const shared = {
    UUID: id.uuid,
    WS_PATH: '/vless',
    XHTTP_PATH: '/xhttp',
    TROJAN_PASSWORD: id.trojanPassword,
    SUB_NAME: process.env.DARLI_SUB_NAME || 'دارلی',
    ...quotaVars(),
  }

  const jobs = []
  if (only === 'both' || only === 'control') {
    jobs.push(
      start({
        label: 'کنترل',
        port: CONTROL_PORT,
        inspectorPort: Number(process.env.DARLI_INSPECTOR_CONTROL || 9330),
        config: wranglerConfig({
          name: 'darli-control',
          entry: CONTROL_ENTRY,
          id: 'darli-local-kv',
          vars: { ...shared, PANEL_PASSWORD: id.panelPassword, PANEL_PATH: '/panel', NODE_HOST },
        }),
      })
    )
  }
  if (only === 'both' || only === 'data') {
    jobs.push(
      start({
        label: 'دیتا',
        port: DATA_PORT,
        inspectorPort: Number(process.env.DARLI_INSPECTOR_DATA || 9331),
        config: wranglerConfig({ name: 'darli-data', entry: DATA_ENTRY, id: 'darli-local-kv', vars: shared }),
      })
    )
  }

  await Promise.all(jobs.map((j) => j.ready))

  const controlUrl = `http://${BIND === '0.0.0.0' ? '127.0.0.1' : BIND}:${CONTROL_PORT}`
  console.log(`
┌──────────────────────────────────────────────────────────────┐
│  دارلی پنل — اپلیکیشن محلی (workerd، همان کدِ پروداکشن)      │
└──────────────────────────────────────────────────────────────┘
  پنل            ${controlUrl}/panel
  رمز پنل        ${id.panelPassword}
  دیتاپلین       http://${BIND === '0.0.0.0' ? '127.0.0.1' : BIND}:${DATA_PORT}  (گره‌ها: ${NODE_HOST}:${DATA_PORT})
  لینک اشتراک    ${controlUrl}/sub/${id.uuid}
  وضعیت سهمیه   ${controlUrl}/api/v1/quota
  ذخیرهٔ محلی     ${path.relative(repoRoot, stateDir)}/  (با rm -rf پاک می‌شود)

  اتصال با کلاینت:  node packages/darli-client/dist/cli.js add --url ${controlUrl} --token ${id.uuid} --probe ${process.env.QUOTA_PROBE_TOKEN || '…'}
  برای خاموش کردن:  Ctrl+C
`)

  const stop = () => {
    for (const j of jobs) j.child.kill('SIGTERM')
    setTimeout(() => process.exit(0), 400)
  }
  process.on('SIGINT', stop)
  process.on('SIGTERM', stop)
  // خودِ لانچر هم یک پروسهٔ بلندمدت است
  setInterval(() => {}, 1 << 30)
}

main().catch((err) => fatal(err?.message ?? String(err)))
