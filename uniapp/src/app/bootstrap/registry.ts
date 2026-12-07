import type { AppModule, QuickEntry } from '@/shared/contracts/module'
import { registerRecycleContributors } from '@/shared/contracts/recycle'
import { registerWhiteRoutes } from '@/shared/contracts/white-list'

/**
 * 模块自注册聚合（Vite 构建期静态展开，零运行期反射开销）。
 *
 * 新增业务模块只需新增 module.ts，无需修改任何全局文件。
 */
const moduleFiles = import.meta.glob<{ default: AppModule }>(
  ['../../platform/*/module.ts', '../../business/*/module.ts'],
  { eager: true },
)

export const registeredModules: AppModule[] = Object.values(moduleFiles)
  .map((mod) => mod.default)
  .sort((a, b) => a.name.localeCompare(b.name))

export const registeredQuickEntries: QuickEntry[] = registeredModules
  .flatMap((m) => m.quickEntries ?? [])
  .sort((a, b) => a.order - b.order)

/** 汇总白名单与回收站 SPI（由 main.ts 在 createApp 时调用） */
export function registerAllModules(): void {
  registerWhiteRoutes(registeredModules.flatMap((m) => m.whiteRoutes ?? []))
  registerRecycleContributors(registeredModules.flatMap((m) => m.recycleContributors ?? []))
}
