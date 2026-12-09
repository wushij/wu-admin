import { describe, expect, it } from 'vitest'
import {
  cancelRiskChallenge,
  requestRiskChallenge,
  resolveRiskChallenge,
  riskChallengeState,
} from '@/app/risk-challenge'

describe('risk-challenge 全局风控人机挑战协调器', () => {
  it('并发触发多次请求时复用同一个弹窗与 Promise，并在验证通过后全部收到同一票据', async () => {
    const p1 = requestRiskChallenge()
    const p2 = requestRiskChallenge()

    expect(p1).toBe(p2)
    expect(riskChallengeState.visible).toBe(true)

    resolveRiskChallenge('ct_slider_risk_ticket_001')

    expect(riskChallengeState.visible).toBe(false)
    await expect(p1).resolves.toBe('ct_slider_risk_ticket_001')
    await expect(p2).resolves.toBe('ct_slider_risk_ticket_001')
  })

  it('用户取消验证时关闭弹窗并解析为 null，后续可再次唤起', async () => {
    const p1 = requestRiskChallenge()
    expect(riskChallengeState.visible).toBe(true)

    cancelRiskChallenge()
    expect(riskChallengeState.visible).toBe(false)
    await expect(p1).resolves.toBeNull()

    const p2 = requestRiskChallenge()
    expect(riskChallengeState.visible).toBe(true)
    resolveRiskChallenge('ct_slider_risk_ticket_002')
    await expect(p2).resolves.toBe('ct_slider_risk_ticket_002')
  })
})
