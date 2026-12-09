/** 安全风控子域类型（从 api.ts 拆出） */

export interface SecurityEventVO {
  id: number
  eventType: string
  principal: string
  /** 登录账号（主体为 user 时后端回填） */
  username?: string | null
  /** 用户昵称（主体为 user 时后端回填） */
  nickname?: string | null
  ipaddr: string
  requestUri: string
  requestMethod: string
  userAgent: string
  riskDelta: number
  totalRiskScore: number
  action: string
  reason: string
  createTime: string
}

export interface SecurityEventPageQuery {
  pageNo?: number
  pageSize?: number
  ipaddr?: string
  eventType?: string
  action?: string
}

export interface RiskSubjectVO {
  /** 主体标识，形如 user:12 / ip:1.2.3.4 */
  principal: string
  /** 主体类型：user / ip */
  principalType: 'user' | 'ip'
  /** 主体自身标识：用户 ID 或 IP */
  principalId: string
  /** 关联的真实 IP */
  ipaddr?: string | null
  /** 用户账号/用户名（主体类型为 user 时存在） */
  username?: string | null
  /** 用户昵称（主体类型为 user 时存在） */
  nickname?: string | null
  /** 滑动窗口内累计风险分 */
  riskScore: number
  /** 风险等级 0～4 */
  riskLevel: number
  /** 风险等级文案 */
  riskLevelText: string
  blocked: boolean
  /** 封禁剩余时长(秒) */
  remainingSeconds: number
  reason: string
  /** 最近一次触发风险的时间 */
  lastEventTime?: string | null
  /** 窗口内事件次数 */
  eventCount: number
}

export interface RiskSubjectPageQuery {
  pageNo?: number
  pageSize?: number
  keyword?: string
  level?: number
  blocked?: boolean
}

export interface SecurityStatsVO {
  todayTotal: number
  todayBlocked: number
  /** 今日自动封禁次数（action=FORBIDDEN） */
  todayForbidden: number
  /** 今日警告次数（action=WARNING） */
  todayWarning: number
  /** 今日挑战次数（action=CHALLENGE） */
  todayChallenge: number
  todayUaBlock: number
  todayReplayBlock: number
  /** 今日蜜罐诱捕命中次数 */
  todayHoneypot: number
  /** 今日越权探测次数 */
  todayPermissionDenied: number
  /** 今日触发应用层限流次数 */
  todayRateLimit?: number
  /** 今日 404 路径扫描次数 */
  todayPathScan?: number
  activeBlockedCount: number
  /** 当前存在风险分的主体总数 */
  activeRiskCount: number
  /** 风险等级分布：等级文案 → 数量 */
  riskLevelDistribution: Record<string, number>
  /** 风险分最高的主体 */
  topRiskSubjects: RiskSubjectVO[]
  /** 后端当前生效的最高档封禁阈值（用于进度条动态分母） */
  riskBanScore?: number
}
