import { get } from '@/shared/http/request'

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

/**
 * 回收站业务类型键。
 *
 * <p>定义在 API 层，供全局组件与页面共用，避免 {@code components/} 反向依赖
 * {@code views/} 的页面私有配置。</p>
 */
export type RecycleTypeKey = Exclude<keyof RecycleSummary, 'total'>

export function getRecycleSummary() {
  return get<RecycleSummary>('/system/recycle/summary')
}
