#!/usr/bin/env node
/**
 * 前端纵向模块化架构守卫（对标后端 ArchUnit，零新增依赖）。
 *
 * 校验规则（详见 docs/frontend-ddd-refactor.md 第 5.2 节）：
 *   R1  模块仅可依赖 shared/*、自身内部、其他模块的 index.ts
 *   R2  禁止跨模块深导内部目录（app 对模块同样只允许 index.ts）
 *   R3  shared/* 不得依赖 app/*、platform/*、business/*
 *   R4  platform/* 禁止依赖 business/*（白名单 config/settings → business/payment/index.ts）
 *   R5  子域间禁止导入对方 pages/ 与私有 components/
 *   R6  domain/ 不得依赖 Vue / Axios / Element Plus / Vue Router
 *   R7  composables/ 不得依赖 pages/、components/；api 不得依赖 composables/、pages/、components/
 *   R8  路由页面组件与 Layout 必须懒加载，path / name 全局不重复
 *   R9  index.ts 禁止导出 pages/* 及 export * from './api'
 *   R10 模块根必须有 module.ts，且 name === 目录名
 *   R11 业务代码禁止绕过 shared/http 直接 axios.create
 *   R12 禁止文件级、模块级及 shared/ 内部能力包级循环依赖
 *   R13 单文件 >500 行 .vue 输出提示（非阻塞）
 *
 * 迁移期约定：旧结构（views/api/components/store/utils/core/router 等）作为 legacy 文件仅做
 * R11 / R13 检查，并以提示形式输出，待阶段 2 搬迁完成后自然消失。
 */
import { existsSync, readFileSync, readdirSync, statSync } from 'node:fs'
import { dirname, join, relative, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const SRC = join(ROOT, 'src')
const toPosix = (p) => p.split(sep).join('/')

const errors = []
const warnings = []
const infos = []
const addError = (rule, file, message) => errors.push({ rule, file, message })
const addWarning = (rule, file, message) => warnings.push({ rule, file, message })

// ───────────────────────────── 文件扫描 ─────────────────────────────

function walk(dir, out = []) {
  if (!existsSync(dir)) return out
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) {
      if (entry.name === 'node_modules' || entry.name === 'dist') continue
      walk(full, out)
    } else if (/\.(ts|tsx|vue)$/.test(entry.name)) {
      out.push(full)
    }
  }
  return out
}

const allFiles = walk(SRC)
const relOf = (abs) => toPosix(relative(SRC, abs))

// ───────────────────────────── 注释与 import 解析 ─────────────────────────────

/** 剥离 JS/TS 注释，保留字符串字面量内容（避免把 URL 中的 // 当注释） */
function stripComments(text) {
  let out = ''
  let i = 0
  let state = 'code'
  while (i < text.length) {
    const c = text[i]
    const n = text[i + 1]
    if (state === 'code') {
      if (c === '/' && n === '/') {
        state = 'line'
        i += 2
        continue
      }
      if (c === '/' && n === '*') {
        state = 'block'
        i += 2
        continue
      }
      if (c === "'") state = 'single'
      else if (c === '"') state = 'double'
      else if (c === '`') state = 'template'
      out += c
      i++
      continue
    }
    if (state === 'line') {
      if (c === '\n') {
        state = 'code'
        out += c
      }
      i++
      continue
    }
    if (state === 'block') {
      if (c === '*' && n === '/') {
        state = 'code'
        i += 2
      } else {
        i++
      }
      continue
    }
    if (c === '\\') {
      out += c + (n ?? '')
      i += 2
      continue
    }
    if (
      (state === 'single' && c === "'") ||
      (state === 'double' && c === '"') ||
      (state === 'template' && c === '`')
    ) {
      state = 'code'
    }
    out += c
    i++
  }
  return out
}

/** 提取 SFC 的 script 内容（普通 script 与 setup 均拼接） */
function extractScript(text, isVue) {
  if (!isVue) return text
  const blocks = []
  const re = /<script[^>]*>([\s\S]*?)<\/script>/g
  let match
  while ((match = re.exec(text))) blocks.push(match[1])
  return blocks.join('\n')
}

const IMPORT_FROM_RE = /(?:^|[^\w$])(?:import|export)\s+(?:[^'"();]*?\s+from\s+)?['"]([^'"]+)['"]/g
const DYNAMIC_IMPORT_RE = /import\s*\(\s*['"]([^'"]+)['"]\s*\)/g

/** 提取 import / export-from / 动态 import 的模块说明符及行号 */
function extractImports(code) {
  const list = []
  const collect = (re) => {
    let m
    while ((m = re.exec(code))) {
      const spec = m[1]
      const line = code.slice(0, m.index).split('\n').length
      list.push({ spec, line })
    }
  }
  collect(IMPORT_FROM_RE)
  collect(DYNAMIC_IMPORT_RE)
  return list
}

/** 解析项目内说明符为绝对文件路径；外部依赖返回 null */
function resolveSpec(spec, fromFile) {
  const clean = spec.split('?')[0]
  let base
  if (clean.startsWith('@/')) base = join(SRC, clean.slice(2))
  else if (clean.startsWith('.')) base = resolve(dirname(fromFile), clean)
  else return null
  const candidates = [
    base,
    `${base}.ts`,
    `${base}.tsx`,
    `${base}.vue`,
    `${base}.js`,
    join(base, 'index.ts'),
    join(base, 'index.vue'),
  ]
  for (const candidate of candidates) {
    if (existsSync(candidate) && statSync(candidate).isFile()) return candidate
  }
  return null
}

// ───────────────────────────── 构建依赖图 ─────────────────────────────

const fileImports = new Map() // abs -> [{ to: abs, spec, line }]
const unresolved = [] // { file, spec, line }
for (const file of allFiles) {
  const raw = readFileSync(file, 'utf8')
  const code = stripComments(extractScript(raw, file.endsWith('.vue')))
  const deps = []
  for (const { spec, line } of extractImports(code)) {
    const resolved = resolveSpec(spec, file)
    if (resolved) deps.push({ to: resolved, spec, line })
    else if (spec.startsWith('@/') || spec.startsWith('.')) unresolved.push({ file, spec, line })
  }
  fileImports.set(file, deps)
}

// ───────────────────────────── 归属判定 ─────────────────────────────

/**
 * 归属解析：
 *  - 新结构：platform/<ctx>/...、business/<ctx>/...、shared/<pkg>/...、app/...
 *  - legacy：views/api/components/composables/constants/core/directives/plugins/router/store/styles/types/utils 等
 *
 * 单切片模块（如 security、payment）的 pages/components/composables 等属于模块级目录，
 * 不是子域，避免 R5 把同模块正常分层误判为跨子域导入。
 */
const MODULE_LEVEL_DIRS = new Set([
  'pages',
  'components',
  'composables',
  'utils',
  'api',
  'constants',
  'styles',
  'stores',
  'types',
  'domain',
])

function ownerOf(rel) {
  const parts = rel.split('/')
  if (parts[0] === 'platform' || parts[0] === 'business') {
    const third = parts[2] ?? ''
    const isModuleLevel = !third || third.endsWith('.ts') || MODULE_LEVEL_DIRS.has(third)
    return { kind: parts[0], name: parts[1], sub: isModuleLevel ? null : third, rel }
  }
  if (parts[0] === 'shared') return { kind: 'shared', name: parts[1] ?? '', rel }
  if (parts[0] === 'app') return { kind: 'app', name: 'app', rel }
  return { kind: 'legacy', name: parts[0] ?? '', rel }
}

/** 根部合法文件：极薄启动入口与 Vue SFC 全局类型声明，不属于 legacy */
const ROOT_FILES = new Set(['main.ts', 'shims-vue.d.ts'])
const isNewStructure = (rel) =>
  ROOT_FILES.has(rel) || ['platform', 'business', 'shared', 'app'].includes(rel.split('/')[0])

// ───────────────────────────── R1 / R2 / R3 / R4 / R5 / R7 ─────────────────────────────

for (const file of allFiles) {
  const fromRel = relOf(file)
  if (!isNewStructure(fromRel)) continue
  const from = ownerOf(fromRel)
  for (const { to, line } of fileImports.get(file) ?? []) {
    const toRel = relOf(to)
    const target = ownerOf(toRel)

    // R3：shared 零向外依赖
    if (from.kind === 'shared' && ['app', 'platform', 'business'].includes(target.kind)) {
      addError('R3', fromRel, `shared 不得依赖 ${target.kind}/*（第 ${line} 行 → ${toRel}）`)
    }

    // R4：platform 禁止依赖 business（登记白名单除外）
    if (from.kind === 'platform' && target.kind === 'business') {
      const whitelisted =
        fromRel.startsWith('platform/config/settings/') && toRel === 'business/payment/index.ts'
      if (!whitelisted) {
        addError('R4', fromRel, `platform 不得依赖 business/*（第 ${line} 行 → ${toRel}）`)
      }
    }

    // R1 / R2：跨模块只允许对方根 index.ts
    if (['platform', 'business'].includes(from.kind) && ['platform', 'business'].includes(target.kind)) {
      if (from.name !== target.name) {
        const facade = `${target.kind}/${target.name}/index.ts`
        if (toRel !== facade) {
          addError('R1', fromRel, `跨模块仅允许导入 ${facade}，实际 ${toRel}（第 ${line} 行）`)
        }
      } else if (from.sub && target.sub && from.sub !== target.sub) {
        // R5：同模块兄弟子域不得导入对方 pages/ 与私有弹窗组件（通用 components 允许复用）
        const isPrivateDialog = /\/components\/[^/]*(?:Dialog|Drawer)\.vue$/.test(toRel)
        if (/\/pages\//.test(toRel) || isPrivateDialog) {
          addError(
            'R5',
            fromRel,
            `子域 ${from.sub} 不得导入兄弟子域 ${target.sub} 的页面/私有弹窗（第 ${line} 行 → ${toRel}）`,
          )
        }
      }
    }

    // 模块不得依赖 app（app 是组合根）；AppModule 类型契约（纯类型）除外
    if (['platform', 'business', 'shared'].includes(from.kind) && target.kind === 'app') {
      const isModuleContract = ['platform', 'business'].includes(from.kind) && toRel === 'app/types/module.ts'
      if (!isModuleContract) {
        addError('R2', fromRel, `业务模块不得依赖 app/*（第 ${line} 行 → ${toRel}）`)
      }
    }

    // R7：composables / api 单向分层
    if (from.kind !== 'legacy' && from.name !== 'app') {
      const fromModuleRoot = `${from.kind}/${from.name}/`
      if (fromRel.includes('/composables/')) {
        if (toRel.startsWith(fromModuleRoot) && (/\/pages\//.test(toRel) || /\/components\//.test(toRel))) {
          addError('R7', fromRel, `composables 不得依赖 pages/components（第 ${line} 行 → ${toRel}）`)
        }
      }
      if (/(^|\/)api\.ts$/.test(fromRel) || fromRel.includes('/api/')) {
        if (
          toRel.startsWith(fromModuleRoot) &&
          (/\/composables\//.test(toRel) || /\/pages\//.test(toRel) || /\/components\//.test(toRel))
        ) {
          addError('R7', fromRel, `api 不得依赖 composables/pages/components（第 ${line} 行 → ${toRel}）`)
        }
      }
    }
  }
}

// ───────────────────────────── R6 domain 零框架依赖 ─────────────────────────────

const FRAMEWORK_PACKAGES = ['vue', 'vue-router', 'pinia', 'axios', 'element-plus', '@element-plus/icons-vue']
for (const file of allFiles) {
  const rel = relOf(file)
  if (!isNewStructure(rel) || !rel.includes('/domain/')) continue
  const raw = readFileSync(file, 'utf8')
  const code = stripComments(extractScript(raw, file.endsWith('.vue')))
  for (const { spec, line } of extractImports(code)) {
    const pkg = FRAMEWORK_PACKAGES.find((p) => spec === p || spec.startsWith(`${p}/`))
    if (pkg) addError('R6', rel, `domain 不得依赖框架 ${pkg}（第 ${line} 行）`)
  }
}

// ───────────────────────────── R8 路由懒加载与唯一性 ─────────────────────────────

const routeFiles = allFiles.filter((f) => {
  const rel = relOf(f)
  return isNewStructure(rel) && (rel.endsWith('/routes.ts') || rel.startsWith('app/router/'))
})
const routePaths = new Map()
const routeNames = new Map()
for (const file of routeFiles) {
  const rel = relOf(file)
  const code = stripComments(extractScript(readFileSync(file, 'utf8'), false))
  const pathRe = /\bpath:\s*['"]([^'"]*)['"]/g
  const nameRe = /\bname:\s*['"]([^'"]+)['"]/g
  let m
  while ((m = pathRe.exec(code))) {
    const key = m[1]
    if (routePaths.has(key)) addError('R8', rel, `路由 path 重复：${key}（另见 ${routePaths.get(key)}）`)
    else routePaths.set(key, rel)
  }
  while ((m = nameRe.exec(code))) {
    const key = m[1]
    if (routeNames.has(key)) addError('R8', rel, `路由 name 重复：${key}（另见 ${routeNames.get(key)}）`)
    else routeNames.set(key, rel)
  }
  const componentRe = /\bcomponent:\s*([^,\n}]+)/g
  while ((m = componentRe.exec(code))) {
    const value = m[1].trim()
    if (value.includes('import(') || value.startsWith('defineAsyncComponent(')) continue
    addError('R8', rel, `路由组件必须使用 () => import() 懒加载，实际：${value}`)
  }
}

// ───────────────────────────── R9 index.ts 出口约束 ─────────────────────────────

for (const file of allFiles) {
  const rel = relOf(file)
  if (!rel.endsWith('/index.ts') && rel !== 'index.ts') continue
  if (!isNewStructure(rel)) continue
  const code = stripComments(readFileSync(file, 'utf8'))
  if (/export\s+\*\s+from\s+['"]\.\/api['"]/.test(code)) {
    addError('R9', rel, "index.ts 禁止 export * from './api'，请显式具名导出")
  }
  if (/export\s+(?:\*|\{[^}]*\})\s+from\s+['"][^'"]*\/?pages\//.test(code)) {
    addError('R9', rel, 'index.ts 禁止导出 pages/*')
  }
}

// ───────────────────────────── R10 module.ts 自注册 ─────────────────────────────

for (const layer of ['platform', 'business']) {
  const layerDir = join(SRC, layer)
  if (!existsSync(layerDir)) continue
  for (const entry of readdirSync(layerDir, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue
    const moduleFile = join(layerDir, entry.name, 'module.ts')
    const rel = `${layer}/${entry.name}/module.ts`
    if (!existsSync(moduleFile)) {
      addError('R10', rel, `模块 ${entry.name} 缺少 module.ts`)
      continue
    }
    const code = stripComments(readFileSync(moduleFile, 'utf8'))
    const nameMatch = code.match(/\bname:\s*['"]([^'"]+)['"]/)
    if (!nameMatch) addError('R10', rel, 'module.ts 缺少 name 字段')
    else if (nameMatch[1] !== entry.name) {
      addError('R10', rel, `module.ts name（${nameMatch[1]}）必须与目录名（${entry.name}）一致`)
    }
  }
}

// ───────────────────────────── R11 唯一 Axios 实例 ─────────────────────────────

for (const file of allFiles) {
  const rel = relOf(file)
  // legacy 的 core/http/request.ts 是待迁移的唯一 Axios 实例所在地，阶段 2 迁入 shared/http 后自然豁免
  if (!isNewStructure(rel)) continue
  if (rel.startsWith('shared/http/')) continue
  const raw = readFileSync(file, 'utf8')
  const code = stripComments(extractScript(raw, file.endsWith('.vue')))
  if (/axios\.create\s*\(/.test(code)) {
    addError('R11', rel, '禁止绕过 shared/http 直接 axios.create')
  }
}

// ───────────────────────────── R12 循环依赖 ─────────────────────────────

function detectCycles(graph) {
  const WHITE = 0
  const GRAY = 1
  const BLACK = 2
  const color = new Map()
  const stack = []
  const cycles = []
  const seen = new Set()
  const visit = (node) => {
    color.set(node, GRAY)
    stack.push(node)
    for (const next of graph.get(node) ?? []) {
      const state = color.get(next) ?? WHITE
      if (state === GRAY) {
        const idx = stack.indexOf(next)
        const cycle = [...stack.slice(idx), next]
        const key = [...cycle].sort().join('|')
        if (!seen.has(key)) {
          seen.add(key)
          cycles.push(cycle)
        }
      } else if (state === WHITE) {
        visit(next)
      }
    }
    stack.pop()
    color.set(node, BLACK)
  }
  for (const node of graph.keys()) {
    if ((color.get(node) ?? WHITE) === WHITE) visit(node)
  }
  return cycles
}

const newFiles = allFiles.filter((f) => isNewStructure(relOf(f)))
const fileGraph = new Map()
for (const file of newFiles) {
  const deps = (fileImports.get(file) ?? []).map((d) => d.to).filter((to) => isNewStructure(relOf(to)))
  fileGraph.set(file, deps)
}
for (const cycle of detectCycles(fileGraph)) {
  addError('R12', relOf(cycle[0]), `文件级循环依赖：${cycle.map(relOf).join(' → ')}`)
}

const moduleGraph = new Map()
const moduleId = (rel) => {
  const owner = ownerOf(rel)
  if (owner.kind === 'platform' || owner.kind === 'business') return `${owner.kind}/${owner.name}`
  if (owner.kind === 'shared') return `shared/${owner.name}`
  if (owner.kind === 'app') return 'app'
  return null
}
for (const file of newFiles) {
  const fromId = moduleId(relOf(file))
  if (!fromId) continue
  const bucket = moduleGraph.get(fromId) ?? new Set()
  for (const { to } of fileImports.get(file) ?? []) {
    const toId = moduleId(relOf(to))
    if (toId && toId !== fromId) bucket.add(toId)
  }
  moduleGraph.set(fromId, bucket)
}
for (const cycle of detectCycles(moduleGraph)) {
  addError('R12', cycle[0], `模块级循环依赖：${cycle.join(' → ')}`)
}

const sharedGraph = new Map()
for (const file of newFiles) {
  const rel = relOf(file)
  if (!rel.startsWith('shared/')) continue
  const fromPkg = rel.split('/')[1]
  const bucket = sharedGraph.get(fromPkg) ?? new Set()
  for (const { to } of fileImports.get(file) ?? []) {
    const toRel = relOf(to)
    if (!toRel.startsWith('shared/')) continue
    const toPkg = toRel.split('/')[1]
    if (toPkg !== fromPkg) bucket.add(toPkg)
  }
  sharedGraph.set(fromPkg, bucket)
}
for (const cycle of detectCycles(sharedGraph)) {
  addError('R12', `shared/${cycle[0]}`, `shared 能力包级循环依赖：${cycle.join(' → ')}`)
}

// ───────────────────────────── R13 大文件提示 + legacy 提示 ─────────────────────────────

for (const file of allFiles) {
  if (!file.endsWith('.vue')) continue
  const lines = readFileSync(file, 'utf8').split('\n').length
  if (lines > 500) infos.push(`R13 ${relOf(file)} 共 ${lines} 行（>500，建议后续专项拆分）`)
}

const legacyFiles = allFiles.filter((f) => !isNewStructure(relOf(f)))
if (legacyFiles.length) {
  addWarning(
    'MIGRATION',
    'src/',
    `仍存在 ${legacyFiles.length} 个 legacy 文件（views/api/components/store/utils 等），阶段 2 搬迁完成后应清零`,
  )
}

// ───────────────────────────── 输出 ─────────────────────────────

const byRule = new Map()
for (const item of errors) {
  const list = byRule.get(item.rule) ?? []
  list.push(item)
  byRule.set(item.rule, list)
}

if (errors.length) {
  for (const [rule, list] of [...byRule.entries()].sort()) {
    console.log(`\n✖ ${rule}（${list.length} 项）`)
    for (const item of list) console.log(`  ${item.file}: ${item.message}`)
  }
}
for (const item of warnings) console.log(`\n⚠ ${item.rule}: ${item.file} ${item.message}`)
if (infos.length) {
  console.log(`\nℹ R13 大文件提示（${infos.length} 项，非阻塞）`)
  for (const line of infos) console.log(`  ${line}`)
}

console.log(
  `\n架构守卫结果：${errors.length} error / ${warnings.length} warning / ${infos.length} info`,
)
if (errors.length) {
  console.log('存在架构违规，退出码 1')
  process.exit(1)
}
console.log('架构校验通过')
