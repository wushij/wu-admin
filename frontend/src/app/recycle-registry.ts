import { registerRecycleContributors } from '@/shared/contracts/recycle'
import type { AppModule } from '@/shared/contracts/module'

/**
 * 聚合各模块的回收站贡献者并注册到 SPI 注册表。
 *
 * <p>与 app/router 使用同一份 module.ts 聚合约定：新增模块只需在 module.ts 声明
 * {@code recycleContributors}，本文件无需修改。</p>
 */
const moduleFiles = import.meta.glob<{ default: AppModule }>(
  ['../platform/*/module.ts', '../business/*/module.ts'],
  { eager: true },
)

export function setupRecycleContributors(): void {
  for (const mod of Object.values(moduleFiles)) {
    const contributors = mod.default.recycleContributors
    if (contributors?.length) {
      registerRecycleContributors(contributors)
    }
  }
}
