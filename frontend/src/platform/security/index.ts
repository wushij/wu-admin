/**
 * security 模块公开出口（跨模块只允许导入本文件）。
 *
 * <p>当前为单切片上下文，暂无跨模块消费方，仅导出安全事件/风险主体类型，
 * 供后续审计看板或风控联动按需复用。</p>
 */
export type {
  SecurityEventVO,
  SecurityEventPageQuery,
  RiskSubjectVO,
  RiskSubjectPageQuery,
  SecurityStatsVO,
} from './api'

export { testRiskAlertWebhook } from './api'
