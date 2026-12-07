#!/usr/bin/env node
/**
 * 微信小程序包体积门禁（零新增依赖）
 *
 * 主包上限默认 2MB，单个分包上限默认 2MB（微信官方限制）。
 * 体积按构建产物实际文件字节计算，排除 sourcemap。
 *
 * 用法：node scripts/check-package-size.mjs
 * 可调：MAIN_PACKAGE_LIMIT_MB / SUB_PACKAGE_LIMIT_MB
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const ROOT = path.resolve(__dirname, '..')
const DIST = path.join(ROOT, 'dist/build/mp-weixin')

const MAIN_LIMIT_MB = Number(process.env.MAIN_PACKAGE_LIMIT_MB || 2)
const SUB_LIMIT_MB = Number(process.env.SUB_PACKAGE_LIMIT_MB || 2)
const MB = 1024 * 1024

const rel = (p) => path.relative(ROOT, p).replace(/\\/g, '/')

function walk(dir, out = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) walk(full, out)
    else out.push(full)
  }
  return out
}

function readJson(file) {
  // 小程序构建产物可能带注释，这里只处理标准 JSON 并给出明确错误
  return JSON.parse(fs.readFileSync(file, 'utf8'))
}

function formatSize(bytes) {
  return `${(bytes / MB).toFixed(2)} MB`
}

function normalize(subPath) {
  return subPath.replace(/\\/g, '/').replace(/^\/+|\/+$/g, '')
}

if (!fs.existsSync(DIST)) {
  console.error(`[package-size] 构建产物不存在：${rel(DIST)}，请先执行 npm run build:mp-weixin`)
  process.exit(1)
}

const appJson = readJson(path.join(DIST, 'app.json'))
const subPackages = appJson.subPackages || []
const subRoots = subPackages.map((sub) => normalize(sub.root))

const allFiles = walk(DIST).filter((file) => !file.endsWith('.map'))
const sizeOf = (files) => files.reduce((total, file) => total + fs.statSync(file).size, 0)

const subStats = subPackages.map((sub, index) => {
  const root = subRoots[index]
  const files = allFiles.filter((file) => {
    const relFromDist = path.relative(DIST, file).replace(/\\/g, '/')
    return relFromDist === root || relFromDist.startsWith(root + '/')
  })
  return { root, bytes: sizeOf(files), fileCount: files.length }
})

const isInSubPackage = (file) => {
  const relFromDist = path.relative(DIST, file).replace(/\\/g, '/')
  return subRoots.some((root) => relFromDist === root || relFromDist.startsWith(root + '/'))
}
const mainFiles = allFiles.filter((file) => !isInSubPackage(file))
const mainBytes = sizeOf(mainFiles)

console.log('[package-size] 主包文件数：', mainFiles.length)
console.log('[package-size] 主包体积：', formatSize(mainBytes), `（上限 ${MAIN_LIMIT_MB} MB）`)
console.log('')
console.log('[package-size] 分包体积：')
for (const stat of subStats) {
  console.log(
    `  - ${stat.root.padEnd(42, ' ')} ${formatSize(stat.bytes).padStart(9, ' ')}` +
      `（上限 ${SUB_LIMIT_MB} MB，${stat.fileCount} 个文件）`,
  )
}

const errors = []
if (mainBytes > MAIN_LIMIT_MB * MB) {
  errors.push(
    `主包 ${formatSize(mainBytes)} 超过上限 ${MAIN_LIMIT_MB} MB（${rel(DIST)}）`,
  )
}
for (const stat of subStats) {
  if (stat.bytes > SUB_LIMIT_MB * MB) {
    errors.push(`分包 ${stat.root} ${formatSize(stat.bytes)} 超过上限 ${SUB_LIMIT_MB} MB`)
  }
}

if (errors.length) {
  console.error('')
  for (const error of errors) console.error(`[package-size] FAIL：${error}`)
  process.exit(1)
}

console.log('')
console.log('[package-size] PASS：主包与各分包均在体积上限内')
