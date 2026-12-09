import { describe, expect, it } from 'vitest'
import {
  formatAction,
  formatEventPrincipalLabel,
  formatEventTypeName,
  getEventTypeTagType,
} from '@/platform/security/utils/securityLogFormatters'

describe('securityLogFormatters 安全风控展示格式化工具', () => {
  it('覆盖全部新增安全事件中文名称与标签颜色', () => {
    expect(formatEventTypeName('RATE_LIMIT')).toBe('触发限流拦截')
    expect(formatEventTypeName('CSRF_BLOCK')).toBe('CSRF 跨站拦截')
    expect(formatEventTypeName('CRYPTO_TAMPER')).toBe('密文篡改拦截')
    expect(formatEventTypeName('CRYPTO_DOWNGRADE')).toBe('明文降级拦截')
    expect(formatEventTypeName('PATH_SCAN')).toBe('404 路径扫描')
    expect(formatEventTypeName('CODE_BRUTE_FORCE')).toBe('验证码爆破')
    expect(formatEventTypeName('MANUAL_BLOCK')).toBe('手动封禁主体')
    expect(formatEventTypeName('MANUAL_UNBLOCK')).toBe('手动解除封禁')

    expect(getEventTypeTagType('RATE_LIMIT')).toBe('warning')
    expect(getEventTypeTagType('PATH_SCAN')).toBe('danger')
    expect(getEventTypeTagType('MANUAL_UNBLOCK')).toBe('success')
  })

  it('区分登录账号维度主体与匿名 IP 维度主体，防止同 IP 分值跳变误解', () => {
    expect(formatEventPrincipalLabel('user:12', '127.0.0.1')).toEqual({
      isUser: true,
      label: '账号 #12',
      subIp: '127.0.0.1',
    })

    expect(formatEventPrincipalLabel('ip:127.0.0.1', '127.0.0.1')).toEqual({
      isUser: false,
      label: '127.0.0.1',
      subIp: '',
    })

    expect(formatEventPrincipalLabel(null, '10.0.0.8')).toEqual({
      isUser: false,
      label: '10.0.0.8',
      subIp: '',
    })
  })

  it('账号主体优先展示后端回填的用户名，昵称次之，均缺失才回退账号 ID', () => {
    expect(formatEventPrincipalLabel('user:12', '127.0.0.1', 'admin', '超级管理员')).toEqual({
      isUser: true,
      label: 'admin',
      subIp: '127.0.0.1',
    })

    expect(formatEventPrincipalLabel('user:12', '127.0.0.1', '', '超级管理员')).toEqual({
      isUser: true,
      label: '超级管理员',
      subIp: '127.0.0.1',
    })

    expect(formatEventPrincipalLabel('user:12', '127.0.0.1', null, null)).toEqual({
      isUser: true,
      label: '账号 #12',
      subIp: '127.0.0.1',
    })
  })

  it('正确格式化全部处置动作，不再丢失 CHALLENGE 与 WARNING', () => {
    expect(formatAction('FORBIDDEN')).toBe('触发封禁')
    expect(formatAction('CHALLENGE')).toBe('要求验证')
    expect(formatAction('WARNING')).toBe('安全告警')
    expect(formatAction('BLOCKED')).toBe('已拦截(阻断)')
  })
})
