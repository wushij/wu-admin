import { describe, expect, it } from 'vitest'
import { buildWsUrl } from '@/shared/ws/client'

describe('shared/ws/client buildWsUrl', () => {
  it('将 https 基址正确转换为 wss:// 并附带一次性 ticket 与 clientId', () => {
    const url = buildWsUrl('https://wushij.com/api', 'tk_abc123', 'cid_001')
    expect(url).toBe('wss://wushij.com/api/ws/message?ticket=tk_abc123&clientId=cid_001')
    expect(url).not.toContain('Authorization=')
  })

  it('将 http 基址正确转换为 ws:// 且保留协议冒号', () => {
    const url = buildWsUrl('http://127.0.0.1:8080/api', 'tk_xyz')
    expect(url).toBe('ws://127.0.0.1:8080/api/ws/message?ticket=tk_xyz')
  })

  it('兼容大写 HTTPS 协议前缀', () => {
    const url = buildWsUrl('HTTPS://app.wushij.com/api', 'tk_upper', 'cid_002')
    expect(url).toBe('wss://app.wushij.com/api/ws/message?ticket=tk_upper&clientId=cid_002')
  })
})
