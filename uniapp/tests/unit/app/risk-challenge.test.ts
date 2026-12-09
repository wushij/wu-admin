import { describe, expect, it } from 'vitest'
import {
  cancelRiskChallenge,
  requestRiskChallenge,
  resolveRiskChallenge,
  riskChallengeState,
} from '@/app/risk-challenge'

describe('UniApp risk-challenge 全局风控滑块协调器', () => {
  it('并发多次调用复用同一滑块验证弹窗，通过后所有请求收到同一票据', async () => {
    const p1 = requestRiskChallenge()
    const p2 = requestRiskChallenge()

    expect(p1).toBe(p2)
    expect(riskChallengeState.visible).toBe(true)

    resolveRiskChallenge('ct_slider_uniapp_001')

    expect(riskChallengeState.visible).toBe(false)
    await expect(p1).resolves.toBe('ct_slider_uniapp_001')
    await expect(p2).resolves.toBe('ct_slider_uniapp_001')
  })

  it('取消滑块时关闭遮罩层并解析为 null', async () => {
    const p = requestRiskChallenge()
    expect(riskChallengeState.visible).toBe(true)

    cancelRiskChallenge()

    expect(riskChallengeState.visible).toBe(false)
    await expect(p).resolves.toBeNull()
  })
})
