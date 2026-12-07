import type { IconName } from './icon'

/** 回收中心列表搜索字段 */
export interface RecycleSearchField {
  key: string
  label: string
  placeholder: string
}

/** 回收详情展示字段 */
export interface RecycleDetailField {
  prop: string
  label: string
  dictType?: string
  tag?: boolean
  format?: 'datetime' | 'bytes'
}

/** 回收行缩略图配置 */
export interface RecycleThumbConfig {
  type: 'avatar' | 'image' | 'file'
  srcField?: string
  nameField?: string
}

/** 回收分页返回的最小结构（与 ApiResult<PageResult<T>> 结构兼容） */
export interface RecyclePageResult {
  data?: {
    list?: Record<string, unknown>[]
    total?: number
  }
}

/**
 * 回收站贡献项 SPI（对齐后端 RecycleSummaryContributor）。
 *
 * 各业务模块在自身 module.ts 中贡献，support/recycle 只消费注册表，
 * 严禁反向依赖 iam / messaging / workorder。
 */
export interface RecycleContributor {
  key: string
  label: string
  theme: string
  icon: IconName
  listPerm: string
  deletePerm: string
  titleField: string
  subField?: string
  subFieldLabel?: string
  hint?: string
  searchFields?: RecycleSearchField[]
  detailFields: RecycleDetailField[]
  thumb?: RecycleThumbConfig
  fetchPage: (params: Record<string, unknown>) => Promise<RecyclePageResult>
  restore: (id: number) => Promise<unknown>
  deletePermanent: (id: number) => Promise<unknown>
}

const contributors: RecycleContributor[] = []

/** 注册回收站贡献项（按 key 去重，后注册覆盖先注册） */
export function registerRecycleContributors(list: RecycleContributor[]): void {
  for (const item of list) {
    const index = contributors.findIndex((c) => c.key === item.key)
    if (index >= 0) contributors[index] = item
    else contributors.push(item)
  }
}

/** 获取全部回收站贡献项（供 support/recycle 消费） */
export function getRecycleContributors(): RecycleContributor[] {
  return contributors
}
