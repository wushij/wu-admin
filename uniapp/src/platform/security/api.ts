import type { PageResult } from '@/shared/http/types'
import { get, post, del } from '@/shared/http/client'
import type {
  SecurityEventVO,
  SecurityEventPageQuery,
  RiskSubjectVO,
  RiskSubjectPageQuery,
  SecurityStatsVO,
} from './types'

/** 分页获取安全拦截事件 */
export function getSecurityEvents(params: SecurityEventPageQuery) {
  return get<PageResult<SecurityEventVO>>('/system/security/events', params)
}

/** 获取安全拦截统计数据 */
export function getSecurityStats() {
  return get<SecurityStatsVO>('/system/security/stats')
}

/** 获取当前处于封禁中的风险名单（不分页，供兼容旧调用） */
export function getRiskList() {
  return get<RiskSubjectVO[]>('/system/security/risk-list')
}

/** 分页查询风险主体，包含未封禁但存在风险分的主体 */
export function getRiskSubjects(params: RiskSubjectPageQuery) {
  return get<PageResult<RiskSubjectVO>>('/system/security/risk-subjects', params)
}

/** 查询风险主体最近的安全事件 */
export function getRiskSubjectEvents(principal: string, limit = 20) {
  return get<SecurityEventVO[]>('/system/security/risk-subject/events', { principal, limit })
}

/** 查询风险主体当前分数与等级 */
export function getRiskSubjectScore(principal: string) {
  return get<{ principal: string; score: number; level: number; levelText: string }>(
    '/system/security/risk-subject/score',
    { principal },
  )
}

/** 解除风险封禁 */
export function unblockRiskSubject(principal: string, resetRisk = true) {
  return post<boolean>('/system/security/unblock', null, {
    params: { principal, resetRisk },
  })
}

/** 手动封禁风险主体 */
export function blockRiskSubject(
  principal: string,
  durationSeconds = 3600,
  reason = '管理员手动封禁',
) {
  return post<boolean>('/system/security/block', null, {
    params: { principal, durationSeconds, reason },
  })
}

/** 删除单条安全事件 */
export function deleteSecurityEvent(id: number) {
  return del<boolean>(`/system/security/events/${id}`)
}

/** 清空安全事件日志 */
export function clearSecurityEvents() {
  return del<boolean>('/system/security/events/clear')
}
