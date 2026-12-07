import type { Component } from 'vue'
import type { ApiResult, PageResult } from '@/shared/http/types'

/**
 * 回收站资源统计。
 *
 * <p>与后端 {@code RecycleSummaryContributor} 各模块贡献的计数保持一致。</p>
 */
export interface RecycleSummary {
  user: number
  role: number
  menu: number
  dept: number
  post: number
  ticket: number
  approval: number
  dict: number
  dictData: number
  announce: number
  job: number
  jobLog: number
  file: number
  gen: number
  total: number
}

/** 回收站业务类型键（由统计结构推导，新增类型时同步扩展 RecycleSummary） */
export type RecycleTypeKey = Exclude<keyof RecycleSummary, 'total'>

/** 回收站列表列定义 */
export interface RecycleColumn {
  prop: string
  label: string
  width?: number
  minWidth?: number
  dictType?: string
  tag?: boolean
}

/** 回收站类型卡片图标渐变色（与工作台 StatCard 色系一致） */
export type RecycleAccent =
  | 'user'
  | 'role'
  | 'menu'
  | 'dept'
  | 'post'
  | 'ticket'
  | 'approval'
  | 'dict'
  | 'dictData'
  | 'announce'
  | 'job'
  | 'jobLog'
  | 'file'
  | 'gen'

/**
 * 回收站资源贡献者（SPI）。
 *
 * <p>由各业务模块在自己的 {@code module.ts} 中声明并注册，回收中心只消费注册表，
 * 从而反转 {@code platform/support/recycle → 各业务模块} 的依赖方向，对齐后端
 * {@code RecycleSummaryContributor} 的 SPI 设计。</p>
 */
export interface RecycleContributor {
  /** 资源类型键，需与后端统计字段一致 */
  key: RecycleTypeKey
  /** 资源名称（类型卡片标题） */
  label: string
  /** 类型卡片图标 */
  icon: Component
  /** 图标渐变色系 */
  accent: RecycleAccent
  /** 查看回收列表所需权限码 */
  permission: string
  /** 彻底删除所需权限码 */
  deletePermission: string
  /** 恢复/删除前的业务提示 */
  hint?: string
  /** 列表列定义 */
  columns: RecycleColumn[]
  /** 可选搜索字段 */
  searchFields?: Array<{ key: string; label: string; placeholder: string }>
  /** 分页查询（参数由回收中心统一透传） */
  fetchPage: (params: Record<string, unknown>) => Promise<ApiResult<PageResult<Record<string, unknown>>>>
  /** 恢复单条记录 */
  restore: (id: number) => Promise<unknown>
  /** 彻底删除单条记录 */
  deletePermanent: (id: number) => Promise<unknown>
}

const contributors = new Map<RecycleTypeKey, RecycleContributor>()

/**
 * 注册回收站资源贡献者。
 *
 * <p>重复注册同一 key 时后者覆盖前者，便于模块热更新与测试隔离。</p>
 */
export function registerRecycleContributors(list: RecycleContributor[]): void {
  for (const contributor of list) {
    contributors.set(contributor.key, contributor)
  }
}

/** 读取全部已注册贡献者（按 key 排序，保证类型卡片顺序稳定） */
export function getRecycleContributors(): RecycleContributor[] {
  return [...contributors.values()].sort((a, b) => a.key.localeCompare(b.key))
}

/** 按资源类型键读取贡献者 */
export function getRecycleContributor(key: string): RecycleContributor | undefined {
  return contributors.get(key as RecycleTypeKey)
}

/** 清空注册表（仅测试使用） */
export function resetRecycleContributors(): void {
  contributors.clear()
}
