import type { IconName } from './icon'
import type { RecycleContributor } from './recycle'

/** 工作台入口分组 */
export type WorkGroupKey =
  | 'system'
  | 'file'
  | 'workflow'
  | 'messaging'
  | 'ai'
  | 'monitor'
  | 'audit'

/** 工作台快捷入口（由各模块 module.ts 自注册） */
export interface QuickEntry {
  key: string
  group: WorkGroupKey
  order: number
  name: string
  desc: string
  permission: string
  icon: IconName
  theme: string
  path: string
}

/** 模块自注册契约（与后端上下文、PC 端 AppModule 同构） */
export interface AppModule {
  /** 必须与所在目录名完全一致（如 'iam'、'workorder'） */
  name: string
  /** 向工作台贡献的快捷入口 */
  quickEntries?: QuickEntry[]
  /** 向回收中心贡献的软删资源 SPI（严禁引入分包内文件） */
  recycleContributors?: RecycleContributor[]
  /** 无需登录的白名单路由 */
  whiteRoutes?: string[]
}
