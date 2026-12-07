import { describe, expect, it } from 'vitest'
import {
  MASK_PLACEHOLDER,
  isMaskedSecret,
  scrubMaskedSecrets,
  secretPlaceholder,
} from '@/platform/config/settings/utils/secret'

describe('platform/config/settings/utils/secret', () => {
  it('识别后端圆点与星号掩码值', () => {
    expect(isMaskedSecret(MASK_PLACEHOLDER)).toBe(true)
    expect(isMaskedSecret('••••')).toBe(true)
    expect(isMaskedSecret('******')).toBe(true)
    expect(isMaskedSecret('***')).toBe(false)
    expect(isMaskedSecret('wx123456')).toBe(false)
    expect(isMaskedSecret('')).toBe(false)
    expect(isMaskedSecret(null)).toBe(false)
  })

  it('递归清理掩码值并记录已配置字段路径', () => {
    const configured: Record<string, boolean> = {}
    const cleaned = scrubMaskedSecrets(
      {
        wechatPay: {
          enabled: true,
          appId: 'wx123456',
          apiV3Key: MASK_PLACEHOLDER,
          privateKey: '••••••',
        },
        alipay: {
          appId: '20210001',
          privateKey: MASK_PLACEHOLDER,
          publicKey: 'MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA',
        },
      },
      'payment',
      configured,
    ) as {
      wechatPay: Record<string, unknown>
      alipay: Record<string, unknown>
    }

    expect(cleaned.wechatPay.appId).toBe('wx123456')
    expect(cleaned.wechatPay.apiV3Key).toBe('')
    expect(cleaned.wechatPay.privateKey).toBe('')
    expect(cleaned.alipay.privateKey).toBe('')
    expect(cleaned.alipay.publicKey).toBe('MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA')

    expect(configured['payment.wechatPay.apiV3Key']).toBe(true)
    expect(configured['payment.wechatPay.privateKey']).toBe(true)
    expect(configured['payment.alipay.privateKey']).toBe(true)
    expect(configured['payment.alipay.publicKey']).toBeUndefined()
  })

  it('生成已配置与未配置时的占位提示', () => {
    expect(secretPlaceholder(true, '应用私钥', 'PKCS8 格式应用私钥')).toBe(
      '已配置有效应用私钥（留空保持不变）',
    )
    expect(secretPlaceholder(false, '应用私钥', 'PKCS8 格式应用私钥')).toBe(
      'PKCS8 格式应用私钥',
    )
    expect(secretPlaceholder(undefined, '授权码', '请输入授权码')).toBe('请输入授权码')
  })
})
