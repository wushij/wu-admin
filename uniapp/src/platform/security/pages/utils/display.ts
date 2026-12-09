import type { RiskSubjectVO } from '@/platform/security/types'

/** 安全筛选标签选项 */
export interface SecurityFilterOption<T = string> {
  label: string
  value: T
}

/** 一级事件类型快捷选项 */
export const primaryEventTypeOptions: SecurityFilterOption<string>[] = [
  { label: '全部', value: '' },
  { label: '爬虫风控', value: 'UA_BLOCK' },
  { label: '蜜罐诱导', value: 'HONEYPOT' },
]

/** 更多细分事件类型选项 */
export const extraEventTypeOptions: SecurityFilterOption<string>[] = [
  { label: '重放攻击', value: 'ANTI_REPLAY' },
  { label: '自动封禁', value: 'RISK_BLOCK' },
  { label: '越权探测', value: 'PERMISSION_DENIED' },
  { label: '签名篡改', value: 'SIGN_FAIL' },
  { label: '密文篡改', value: 'CRYPTO_TAMPER' },
  { label: '明文降级', value: 'CRYPTO_DOWNGRADE' },
  { label: 'CSRF 拦截', value: 'CSRF_BLOCK' },
  { label: '触发限流', value: 'RATE_LIMIT' },
  { label: '404 扫描', value: 'PATH_SCAN' },
  { label: '登录失败', value: 'LOGIN_FAIL' },
  { label: '验证码失败', value: 'CAPTCHA_FAIL' },
  { label: '滑块连续失败', value: 'CAPTCHA_ABUSE' },
  { label: '验证码爆破', value: 'CODE_BRUTE_FORCE' },
  { label: '时间戳超窗', value: 'TIMESTAMP_INVALID' },
  { label: '超大请求体', value: 'BODY_TOO_LARGE' },
  { label: '翻页遍历', value: 'PAGE_SCAN' },
  { label: '批量导出', value: 'BULK_EXPORT' },
  { label: '风控挑战', value: 'RISK_CHALLENGE' },
  { label: '手动封禁', value: 'MANUAL_BLOCK' },
  { label: '手动解封', value: 'MANUAL_UNBLOCK' },
]

/** 风险等级筛选项 */
export const riskLevelOptions: Array<SecurityFilterOption<number | undefined>> = [
  { label: '全部', value: undefined },
  { label: '关注', value: 1 },
  { label: '警告', value: 2 },
  { label: '挑战', value: 3 },
  { label: '临时封禁', value: 4 },
  { label: '最高档封禁', value: 5 },
]

/** 封禁状态筛选项 */
export const riskBlockedOptions: Array<SecurityFilterOption<boolean | undefined>> = [
  { label: '全部', value: undefined },
  { label: '已封禁', value: true },
  { label: '未封禁', value: false },
]

/** 手动封禁时长选项（秒） */
export const blockDurationOptions: SecurityFilterOption<number>[] = [
  { label: '1 小时', value: 3600 },
  { label: '6 小时', value: 21600 },
  { label: '24 小时', value: 86400 },
  { label: '7 天', value: 604800 },
  { label: '30 天', value: 2592000 },
]

/** 将安全事件类型编码映射为中文展示名称 */
export function formatEventTypeName(type: string): string {
  switch (type) {
    case 'UA_BLOCK':
      return '爬虫工具拦截'
    case 'ANTI_REPLAY':
      return '重放攻击拦截'
    case 'SIGN_FAIL':
      return '数字签名篡改'
    case 'TIMESTAMP_INVALID':
      return '时间戳超窗'
    case 'BODY_TOO_LARGE':
      return '超大请求体'
    case 'RISK_BLOCK':
      return '风控累计封禁'
    case 'HONEYPOT':
      return '蜜罐诱捕触发'
    case 'LOGIN_FAIL':
      return '登录失败'
    case 'CAPTCHA_FAIL':
      return '验证码失败'
    case 'CAPTCHA_ABUSE':
      return '滑块连续失败'
    case 'PERMISSION_DENIED':
      return '越权探测'
    case 'PAGE_SCAN':
      return '翻页遍历'
    case 'BULK_EXPORT':
      return '批量导出'
    case 'RISK_CHALLENGE':
      return '风控挑战'
    case 'RATE_LIMIT':
      return '触发限流拦截'
    case 'CSRF_BLOCK':
      return 'CSRF 跨站拦截'
    case 'CRYPTO_TAMPER':
      return '密文篡改拦截'
    case 'CRYPTO_DOWNGRADE':
      return '明文降级拦截'
    case 'PATH_SCAN':
      return '404 路径扫描'
    case 'CODE_BRUTE_FORCE':
      return '验证码爆破'
    case 'MANUAL_BLOCK':
      return '手动封禁主体'
    case 'MANUAL_UNBLOCK':
      return '手动解除封禁'
    default:
      return type || '未知事件'
  }
}

/** 根据事件类型返回标签语义色调 */
export function eventTypeTone(type: string): 'warning' | 'danger' | 'primary' | 'default' {
  switch (type) {
    case 'UA_BLOCK':
    case 'CAPTCHA_FAIL':
    case 'LOGIN_FAIL':
    case 'RATE_LIMIT':
      return 'warning'
    case 'TIMESTAMP_INVALID':
    case 'BODY_TOO_LARGE':
    case 'RISK_CHALLENGE':
    case 'MANUAL_UNBLOCK':
      return 'primary'
    default:
      return 'danger'
  }
}

/** 将处置动作编码映射为中文文案 */
export function formatAction(action: string): string {
  switch (action) {
    case 'FORBIDDEN':
      return '触发封禁'
    case 'CHALLENGE':
      return '要求验证'
    case 'WARNING':
      return '安全告警'
    case 'BLOCKED':
      return '已拦截(阻断)'
    default:
      return action || '未知'
  }
}

/** 根据处置动作返回标签语义色调 */
export function actionTone(action: string): 'warning' | 'danger' | 'primary' | 'default' {
  switch (action) {
    case 'FORBIDDEN':
      return 'danger'
    case 'CHALLENGE':
    case 'WARNING':
      return 'warning'
    default:
      return 'default'
  }
}

/** 格式化剩余封禁秒数为可读中文时长 */
export function formatRemainingSeconds(sec: number): string {
  if (!sec || sec <= 0) return '已到期'
  if (sec < 60) return `${sec} 秒`
  const minutes = Math.floor(sec / 60)
  if (minutes < 60) return `${minutes} 分钟`
  const hours = Math.floor(minutes / 60)
  const remMinutes = minutes % 60
  if (hours < 24) return `${hours} 小时 ${remMinutes} 分`
  const days = Math.floor(hours / 24)
  const remHours = hours % 24
  return `${days} 天 ${remHours} 小时`
}

/** 构造风险主体列表卡片标题 */
export function formatSubjectTitle(item: RiskSubjectVO): string {
  if (item.principalType === 'user' && (item.username || item.nickname)) {
    const name = item.nickname ? `${item.nickname} (${item.username || ''})` : item.username
    return `${name} · ID: ${item.principalId}`
  }
  return item.principal
}
