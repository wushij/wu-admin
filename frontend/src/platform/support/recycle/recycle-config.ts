import type {
  RecycleAccent,
  RecycleColumn,
  RecycleContributor,
  RecycleTypeKey,
} from '@/shared/contracts/recycle'
import { getRecycleContributor, getRecycleContributors } from '@/shared/contracts/recycle'

// 类型定义已收敛至 shared/contracts/recycle，此处保留转出以兼容页面内既有引用
export type { RecycleAccent, RecycleColumn, RecycleTypeKey }
export type RecycleTypeConfig = RecycleContributor

/**
 * 读取全部已注册的回收资源类型。
 *
 * <p>数据由各业务模块在 module.ts 中通过 {@code registerRecycleContributors} 注册，
 * 回收中心不再静态导入各模块 API（SPI 反转依赖）。</p>
 */
export function getRecycleTypes(): RecycleTypeConfig[] {
  return getRecycleContributors()
}

/** 按资源类型键读取回收配置 */
export function getRecycleType(key: string): RecycleTypeConfig | undefined {
  return getRecycleContributor(key)
}
