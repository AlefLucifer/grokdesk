// دارلی کلاینت — esbuild 单文件 ESM + shebang（与 packages/cli 同一口径）
import { build } from 'esbuild'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const pkgRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const outFile = resolve(pkgRoot, 'dist/cli.js')

mkdirSync(resolve(pkgRoot, 'dist'), { recursive: true })
await build({
  entryPoints: [resolve(pkgRoot, 'src/cli.ts')],
  outfile: outFile,
  bundle: true,
  format: 'esm',
  platform: 'node',
  target: 'node20',
  minify: false,
  legalComments: 'none',
  banner: { js: '#!/usr/bin/env node' },
})

const first = readFileSync(outFile, 'utf8').split('\n')
if (!first[0]?.startsWith('#!')) throw new Error('[darli-client] 产物缺少 shebang')
if (first[1]?.startsWith('#!')) {
  writeFileSync(outFile, [first[0], ...first.slice(2)].join('\n'), 'utf8')
}
console.log(`[darli-client] dist/cli.js 已生成`)
