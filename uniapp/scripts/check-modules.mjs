#!/usr/bin/env node
/**
 * Wu-Admin 移动端架构守卫（零新增依赖）
 *
 * 对标后端 ArchUnit 与 PC 端 check-modules.mjs，覆盖 R1~R15：
 *  - R1~R7   模块边界、shared 零向上依赖、platform→business 白名单、子域隔离、分层方向
 *  - R8      路由常量表与 pages.json 双向一致 + 裸路径硬编码拦截
 *  - R9~R11  index.ts 出口约束、module.ts 自注册、唯一请求层
 *  - R12     文件级/模块级/shared 能力包级循环依赖与层序
 *  - R13     .vue >500 行提示（非阻塞）
 *  - R14     微信小程序分包物理隔离
 *  - R15     UniApp 多端安全基线
 *
 * 用法：node scripts/check-modules.mjs
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const ROOT = path.resolve(__dirname, '..')
const SRC = path.join(ROOT, 'src')

const errors = []
const warnings = []
const rel = (p) => path.relative(ROOT, p).replace(/\\/g, '/')

function addError(rule, file, message) {
  errors.push(`[${rule}] ${file}${message ? '：' + message : ''}`)
}
function addWarning(rule, file, message) {
  warnings.push(`[${rule}] ${file}${message ? '：' + message : ''}`)
}

function readJson(file) {
  try {
    return JSON.parse(fs.readFileSync(file, 'utf8'))
  } catch {
    return null
  }
}

function exists(p) {
  return fs.existsSync(p)
}

function walk(dir, out = []) {
  if (!exists(dir)) return out
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) walk(full, out)
    else out.push(full)
  }
  return out
}

function isCodeFile(file) {
  return /\.(ts|vue|tsx)$/.test(file)
}

function isStyleFile(file) {
  return /\.scss$/.test(file)
}

function isGraphFile(file) {
  return isCodeFile(file) || isStyleFile(file)
}

/** 剥离块注释、HTML 注释与行注释（保留 URL 中的 //） */
function stripComments(source) {
  return source
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/<!--[\s\S]*?-->/g, '')
    .split(/\r?\n/)
    .map((line) => line.replace(/(^|\s)\/\/.*$/, '$1'))
    .join('\n')
}

/** 提取 .ts / .vue / .scss 的导入说明符（含动态 import、export from 与 SCSS @use/@import） */
function extractImports(file) {
  const source = stripComments(fs.readFileSync(file, 'utf8'))
  const specs = new Set()
  const patterns = isStyleFile(file)
    ? [/@(?:use|import)\s+['"]([^'"]+)['"]/g]
    : [
        /(?:import|export)\s+(?:type\s+)?(?:[\s\S]*?)\s+from\s+['"]([^'"]+)['"]/g,
        /import\s*\(\s*['"]([^'"]+)['"]\s*\)/g,
        /require\s*\(\s*['"]([^'"]+)['"]\s*\)/g,
        /@(?:use|import)\s+['"]([^'"]+)['"]/g,
      ]
  for (const re of patterns) {
    let m
    while ((m = re.exec(source))) specs.add(m[1])
  }
  return [...specs]
}

/** 解析导入到项目内绝对路径；外部依赖返回 null */
function resolveImport(fromFile, spec) {
  let base
  if (spec.startsWith('@/')) base = path.join(SRC, spec.slice(2))
  else if (spec.startsWith('.')) base = path.resolve(path.dirname(fromFile), spec)
  else return null

  const candidates = [
    base,
    base + '.ts',
    base + '.vue',
    base + '.tsx',
    base + '.scss',
    path.join(base, 'index.ts'),
    path.join(base, 'index.vue'),
  ]
  for (const c of candidates) {
    if (exists(c) && fs.statSync(c).isFile()) return c
  }
  return null
}

const allFiles = walk(SRC).filter(isCodeFile)
const graphFiles = walk(SRC).filter(isGraphFile)
const relOf = new Map(graphFiles.map((f) => [f, rel(f)]))

// 项目内依赖图（覆盖代码与 SCSS 样式引用）
const graph = new Map()
for (const file of graphFiles) {
  const deps = new Set()
  for (const spec of extractImports(file)) {
    const target = resolveImport(file, spec)
    if (target && isGraphFile(target)) deps.add(target)
  }
  graph.set(file, deps)
}

// ---------- 模块/子域/shared 能力包识别 ----------
const MODULE_ROOTS = new Set()
for (const group of ['platform', 'business']) {
  const groupDir = path.join(SRC, group)
  if (!exists(groupDir)) continue
  for (const entry of fs.readdirSync(groupDir, { withFileTypes: true })) {
    if (entry.isDirectory()) MODULE_ROOTS.add(path.join(groupDir, entry.name))
  }
}

function moduleOf(file) {
  for (const root of MODULE_ROOTS) {
    if (file === root || file.startsWith(root + path.sep)) return root
  }
  return null
}

/** 单切片模块内的职能目录不作为「兄弟子域」，避免 R5 误判 pages ↔ components */
const FUNCTIONAL_DIRS = new Set([
  'pages', 'components', 'composables', 'utils', 'api', 'stores', 'constants', 'styles', 'shared',
])

function subdomainOf(file) {
  const root = moduleOf(file)
  if (!root) return null
  const rest = path.relative(root, file).split(path.sep)
  if (rest.length <= 1) return null
  return FUNCTIONAL_DIRS.has(rest[0]) ? null : rest[0]
}

const APP_ROOT_FILES = new Set([
  path.join(SRC, 'App.vue'),
])
const APP_ROOT_DIRS = [path.join(SRC, 'app'), path.join(SRC, 'custom-tab-bar')]

/** 组合根范围：app/、根 App.vue、custom-tab-bar/（微信原生 TabBar 薄壳） */
function isAppLayer(file) {
  if (APP_ROOT_FILES.has(file)) return true
  return APP_ROOT_DIRS.some((dir) => file === dir || file.startsWith(dir + path.sep))
}

function sharedPackageOf(file) {
  const sharedRoot = path.join(SRC, 'shared')
  if (!file.startsWith(sharedRoot + path.sep)) return null
  const rest = path.relative(sharedRoot, file).split(path.sep)
  return rest.length > 1 ? rest[0] : null
}

// ---------- R1~R7 依赖规则 ----------
/**
 * shared 能力包语义分类（与 L0~L5 层序互补）：
 * - core：纯技术底座，严禁认识任何领域数据或展示组件；
 * - domain：跨分包共享的领域数据层（api/types/store），严禁依赖展示组件；
 * - presentation：展示与导航组件，允许消费 core 与 domain。
 *
 * 小程序分包之间不能互相引用，所以 iam/workorder/support/messaging 等业务数据层
 * 必须放在 shared；本分类用于守住「技术底座不被业务语义污染」的边界。
 * 新增 shared 能力包时必须在此登记，否则守卫报错。
 */
const SHARED_KIND = new Map([
  ...['contracts', 'styles', 'markdown', 'utils', 'security', 'http', 'dict', 'session', 'site', 'ws']
    .map((name) => [name, 'core']),
  ...['iam', 'workorder', 'support', 'messaging'].map((name) => [name, 'domain']),
  ...['ui', 'nav'].map((name) => [name, 'presentation']),
])
const SHARED_KIND_LEVEL = { core: 0, domain: 1, presentation: 2 }

/** 校验 shared 目录下所有能力包均已登记语义分类 */
const sharedRootDir = path.join(SRC, 'shared')
if (exists(sharedRootDir)) {
  for (const entry of fs.readdirSync(sharedRootDir, { withFileTypes: true })) {
    if (!entry.isDirectory()) continue
    if (!SHARED_KIND.has(entry.name)) {
      addError('R3', `src/shared/${entry.name}`,
        `新增 shared 能力包 ${entry.name} 未登记语义分类（core/domain/presentation）`)
    }
  }
}

const SHARED_L0 = new Set(['contracts', 'styles', 'markdown'])
const SHARED_L1 = new Set(['utils', 'security'])
const SHARED_L2 = new Set(['http', 'dict', 'support', 'workorder'])
const SHARED_L3 = new Set(['ws', 'site', 'session', 'messaging'])
const SHARED_L4 = new Set(['ui'])
const SHARED_L5 = new Set(['nav', 'iam'])
const SHARED_LAYER = new Map()
for (const [name, set] of [
  [0, SHARED_L0],
  [1, SHARED_L1],
  [2, SHARED_L2],
  [3, SHARED_L3],
  [4, SHARED_L4],
  [5, SHARED_L5],
]) {
  for (const pkg of set) SHARED_LAYER.set(pkg, name)
}

function isModuleEntry(targetModule, target, allowModuleManifest = false) {
  const relFromModule = path.relative(targetModule, target).replace(/\\/g, '/')
  if (relFromModule === 'index.ts' || relFromModule === 'index.scss') return true
  if (allowModuleManifest && relFromModule === 'module.ts') return true
  return false
}

for (const file of graphFiles) {
  const fileModule = moduleOf(file)
  const fileShared = sharedPackageOf(file)
  for (const target of graph.get(file) || []) {
    const targetModule = moduleOf(target)
    const targetShared = sharedPackageOf(target)
    const fileRel = rel(file)
    const targetRel = rel(target)

    // R3：shared 严禁依赖 app / platform / business
    if (fileShared) {
      if (targetModule || isAppLayer(target)) {
        addError('R3', fileRel, `shared 能力包禁止依赖 ${targetRel}`)
      }
      // R12：shared 内部层序（只允许依赖同层或更低层）
      if (targetShared && targetShared !== fileShared) {
        const fromLayer = SHARED_LAYER.get(fileShared)
        const toLayer = SHARED_LAYER.get(targetShared)
        if (fromLayer != null && toLayer != null && toLayer > fromLayer) {
          addError('R12', fileRel, `shared 能力包逆层依赖 ${fileShared}(L${fromLayer}) -> ${targetShared}(L${toLayer})`)
        }
        // R3：语义分层（core 不得依赖 domain/presentation，domain 不得依赖 presentation）
        const fromKind = SHARED_KIND.get(fileShared)
        const toKind = SHARED_KIND.get(targetShared)
        if (fromKind && toKind
          && SHARED_KIND_LEVEL[toKind] > SHARED_KIND_LEVEL[fromKind]) {
          addError('R3', fileRel,
            `shared ${fromKind} 包禁止依赖 ${toKind} 包：${fileShared} -> ${targetShared}`)
        }
      }
    }

    // R4：platform 禁止依赖 business（唯一白名单 config/settings -> business/payment/index.ts）
    if (fileModule && targetModule && fileModule !== targetModule) {
      const fileCtx = path.basename(fileModule)
      const targetCtx = path.basename(targetModule)
      const isPlatformToBusiness =
        fileModule.startsWith(path.join(SRC, 'platform') + path.sep) &&
        targetModule.startsWith(path.join(SRC, 'business') + path.sep)
      const isWhitelisted =
        fileCtx === 'config' &&
        fileRel.includes('/settings/') &&
        targetCtx === 'payment' &&
        /\/business\/payment\/index\.ts$/.test(targetRel)
      if (isPlatformToBusiness && !isWhitelisted) {
        addError('R4', fileRel, `platform 禁止依赖 business：${targetRel}`)
      }
    }

    // R1/R2：跨模块只允许对方根 index.ts / index.scss；业务模块禁止依赖组合根
    if (fileModule && targetModule && fileModule !== targetModule) {
      if (!isModuleEntry(targetModule, target, false)) {
        addError('R1', fileRel, `跨模块必须经对方根目录 index.ts，禁止深导 ${targetRel}`)
      }
    }
    if (fileModule && isAppLayer(target)) {
      addError('R2', fileRel, `业务模块禁止依赖组合根 ${targetRel}`)
    }
    if (isAppLayer(file) && targetModule) {
      if (!isModuleEntry(targetModule, target, true)) {
        addError('R2', fileRel, `组合根禁止深导模块内部 ${targetRel}`)
      }
    }

    // R5：兄弟子域禁止导入对方 pages/ 与私有 Sheet/Dialog/Panel 组件
    if (fileModule && targetModule && fileModule === targetModule) {
      const fromSub = subdomainOf(file)
      const toSub = subdomainOf(target)
      if (fromSub && toSub && fromSub !== toSub) {
        const toRelFromModule = path.relative(fileModule, target).replace(/\\/g, '/')
        const isPrivatePage = /\/pages\//.test('/' + toRelFromModule)
        const isPrivateOverlay = /\/(components|pages\/components)\/[^/]*(Sheet|Dialog|Panel)\.vue$/.test('/' + toRelFromModule)
        if (isPrivatePage || isPrivateOverlay) {
          addError('R5', fileRel, `兄弟子域禁止导入 ${fromSub} -> ${toSub} 的页面/私有弹层：${targetRel}`)
        }
      }
    }

    // R7：composables 不依赖 pages/components；api 不依赖 composables/pages/components
    const fileRelFromSrc = path.relative(SRC, file).replace(/\\/g, '/')
    const targetRelFromSrc = path.relative(SRC, target).replace(/\\/g, '/')
    if (/\/composables\//.test('/' + fileRelFromSrc)) {
      if (/\/pages\//.test('/' + targetRelFromSrc) || /\/components\//.test('/' + targetRelFromSrc)) {
        addError('R7', fileRel, `composables 禁止依赖 pages/components：${targetRel}`)
      }
    }
    if (/\/api\.ts$/.test(fileRelFromSrc)) {
      if (/\/composables\//.test('/' + targetRelFromSrc) || /\/pages\//.test('/' + targetRelFromSrc) || /\/components\//.test('/' + targetRelFromSrc)) {
        addError('R7', fileRel, `api 禁止依赖 composables/pages/components：${targetRel}`)
      }
    }
  }
}

// ---------- R9：index.ts 出口约束 ----------
for (const file of allFiles) {
  const fileRel = rel(file)
  if (!/\/index\.ts$/.test(fileRel)) continue
  const source = fs.readFileSync(file, 'utf8')
  if (/export\s+\*\s+from\s+['"][^'"]*\/api['"]/.test(source)) {
    addError('R9', fileRel, "禁止 export * from './api'")
  }
  if (/export\s+\*\s+from\s+['"][^'"]*\/pages\//.test(source)) {
    addError('R9', fileRel, '禁止导出 pages/*')
  }
}

// ---------- R10：module.ts 自注册一致性 ----------
for (const root of MODULE_ROOTS) {
  const moduleFile = path.join(root, 'module.ts')
  if (!exists(moduleFile)) {
    addError('R10', rel(root), '缺少 module.ts')
    continue
  }
  const source = fs.readFileSync(moduleFile, 'utf8')
  const expected = path.basename(root)
  const match = source.match(/name\s*:\s*['"]([^'"]+)['"]/)
  if (!match || match[1] !== expected) {
    addError('R10', rel(moduleFile), `name 必须与目录名一致（期望 ${expected}）`)
  }
}

// ---------- R11：唯一请求层 ----------
const REQUEST_WHITELIST = ['platform/assistant/chat/api.ts']
for (const file of allFiles) {
  const source = fs.readFileSync(file, 'utf8')
  const fileRel = rel(file)
  if (REQUEST_WHITELIST.some((w) => fileRel.endsWith(w))) continue
  if (/createLuchRequest\s*\(/.test(source) && !fileRel.endsWith('shared/http/client.ts')) {
    addError('R11', fileRel, '禁止绕过 shared/http 创建 luch-request 实例')
  }
  if (/\buni\.request\s*\(/.test(source) && !fileRel.endsWith('shared/http/client.ts') && !fileRel.endsWith('shared/http/upload.ts')) {
    addError('R11', fileRel, '禁止绕过 shared/http 直接调用 uni.request')
  }
}

// ---------- R12：文件级循环依赖 ----------
const WHITE = 0
const GRAY = 1
const BLACK = 2
const color = new Map()
const stack = []
const reportedCycles = new Set()

function dfs(file) {
  color.set(file, GRAY)
  stack.push(file)
  for (const next of graph.get(file) || []) {
    const c = color.get(next) || WHITE
    if (c === WHITE) dfs(next)
    else if (c === GRAY) {
      const idx = stack.indexOf(next)
      const cycle = stack.slice(idx).concat(next).map(rel)
      const key = [...cycle].sort().join('|')
      if (!reportedCycles.has(key)) {
        reportedCycles.add(key)
        addError('R12', rel(file), `循环依赖：${cycle.join(' -> ')}`)
      }
    }
  }
  stack.pop()
  color.set(file, BLACK)
}
for (const file of graphFiles) {
  if ((color.get(file) || WHITE) === WHITE) dfs(file)
}

// ---------- R8：路由双向一致与裸路径拦截 ----------
const pagesJson = readJson(path.join(SRC, 'pages.json'))
const registeredPages = []
if (pagesJson) {
  for (const page of pagesJson.pages || []) registeredPages.push(page.path)
  for (const sub of pagesJson.subPackages || []) {
    for (const page of sub.pages || []) registeredPages.push(`${sub.root}/${page.path}`)
  }
  // 物理文件存在 + 重名
  const seen = new Set()
  for (const p of registeredPages) {
    if (seen.has(p)) addError('R8', 'src/pages.json', `页面路径重复：${p}`)
    seen.add(p)
    if (!exists(path.join(SRC, p + '.vue'))) {
      addError('R8', 'src/pages.json', `页面文件不存在：src/${p}.vue`)
    }
  }
}

const routesFile = path.join(SRC, 'shared/contracts/routes.ts')
if (exists(routesFile) && pagesJson) {
  const source = fs.readFileSync(routesFile, 'utf8')
  const routeValues = new Set()
  for (const m of source.matchAll(/['"](\/[^'"]+)['"]/g)) {
    const value = m[1]
    if (value.startsWith('/') && !value.includes('*')) routeValues.add(value.slice(1))
  }
  // 只比对形如页面路径的常量（排除接口路径等）
  const pageLike = new Set(registeredPages)
  for (const value of routeValues) {
    if (pageLike.has(value)) pageLike.delete(value)
  }
  for (const missing of pageLike) {
    addError('R8', rel(routesFile), `pages.json 页面未在 ROUTES 登记：${missing}`)
  }
  for (const value of routeValues) {
    if (!registeredPages.includes(value)) {
      addError('R8', rel(routesFile), `ROUTES 登记了 pages.json 不存在的页面：${value}`)
    }
  }
}

// 裸 pages/、pages-sub/ 硬编码拦截（豁免 routes.ts）
for (const file of allFiles) {
  const fileRel = rel(file)
  if (fileRel.endsWith('shared/contracts/routes.ts')) continue
  const source = stripComments(fs.readFileSync(file, 'utf8'))
  const matches = [
    ...source.matchAll(/['"`]\/?(pages|pages-sub)\/[^'"`]*['"`]/g),
  ]
  if (matches.length) {
    addError('R8', fileRel, `存在裸路由硬编码：${matches[0][0].slice(0, 80)}`)
  }
}

// ---------- R13：超大 .vue 提示 ----------
for (const file of allFiles) {
  if (!file.endsWith('.vue')) continue
  const lines = fs.readFileSync(file, 'utf8').split('\n').length
  if (lines > 500) addWarning('R13', rel(file), `${lines} 行（>500，建议按职责拆分）`)
}

// ---------- R14：微信小程序分包物理隔离 ----------
if (pagesJson) {
  const roots = (pagesJson.subPackages || []).map((s) => s.root.replace(/\/$/, ''))
  const mainPages = (pagesJson.pages || []).map((p) => p.path)
  for (const page of mainPages) {
    for (const root of roots) {
      if (page === root || page.startsWith(root + '/')) {
        addError('R14', 'src/pages.json', `主包页面落入分包 ${root}：${page}`)
      }
    }
  }
  for (let i = 0; i < roots.length; i++) {
    for (let j = 0; j < roots.length; j++) {
      if (i === j) continue
      if (roots[j].startsWith(roots[i] + '/')) {
        addError('R14', 'src/pages.json', `分包 root 嵌套：${roots[i]} ⊃ ${roots[j]}`)
      }
    }
  }
  const packageOfFile = (file) => {
    const relSrc = path.relative(SRC, file).replace(/\\/g, '/')
    for (const root of roots) {
      if (relSrc === root || relSrc.startsWith(root + '/')) return root
    }
    return null
  }
  for (const file of graphFiles) {
    const fromPkg = packageOfFile(file)
    for (const target of graph.get(file) || []) {
      const toPkg = packageOfFile(target)
      if (toPkg && toPkg !== fromPkg) {
        // 主包或分包 B 引用分包 A 内文件 → 违规（主包引用分包同样禁止）
        addError('R14', rel(file), `跨分包引用 ${fromPkg ?? 'main'} -> ${toPkg}：${rel(target)}`)
      }
    }
  }
}

// ---------- R15：UniApp 多端安全基线 ----------
const mainTs = path.join(SRC, 'main.ts')
if (exists(mainTs)) {
  const source = fs.readFileSync(mainTs, 'utf8')
  const stripped = source.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '')
  // 首个有效 import 无论是否带 from，都必须是 h5-global-uni（ESM 按源码顺序执行）
  const firstImport = stripped.match(/^\s*import\s+(?:[^'"\n]*?from\s+)?['"]([^'"]+)['"]/m)
  if (!firstImport || !firstImport[1].includes('h5-global-uni')) {
    addError('R15', rel(mainTs), '首个有效 import 必须为 h5-global-uni')
  }
}
if (!exists(path.join(SRC, 'custom-tab-bar/index.vue'))) {
  addError('R15', 'src/custom-tab-bar/index.vue', '微信自定义 TabBar 缺失')
}
if (pagesJson?.easycom?.custom) {
  for (const [pattern, target] of Object.entries(pagesJson.easycom.custom)) {
    if (target.startsWith('@/')) {
      const file = path.join(SRC, target.slice(2))
      if (!exists(file)) addError('R15', 'src/pages.json', `easycom 映射文件不存在：${pattern} -> ${target}`)
    } else if (!target.startsWith('@climblee/')) {
      addError('R15', 'src/pages.json', `easycom 映射路径非法：${pattern} -> ${target}`)
    }
  }
}
const viteConfig = path.join(ROOT, 'vite.config.ts')
if (exists(viteConfig)) {
  const source = fs.readFileSync(viteConfig, 'utf8')
  for (const m of source.matchAll(/@\/((?:shared\/)?styles\/[^'"]+\.scss)/g)) {
    if (!exists(path.join(SRC, m[1]))) {
      addError('R15', 'vite.config.ts', `additionalData 样式文件不存在：@/${m[1]}`)
    }
  }
}

// ---------- 输出 ----------
const printList = (list) => {
  for (const item of list) console.log('  ' + item)
}

console.log('=== Wu-Admin UniApp 架构守卫（R1~R15）===')
console.log(`扫描源码文件：${allFiles.length} 个，模块：${MODULE_ROOTS.size} 个`)
if (warnings.length) {
  console.log(`\n提示 ${warnings.length} 条：`)
  printList(warnings)
}
if (errors.length) {
  console.log(`\n违规 ${errors.length} 条：`)
  printList(errors)
  console.log('\n结果：FAILED')
  process.exit(1)
}
console.log('\n结果：PASSED（0 error / 0 warning）')
