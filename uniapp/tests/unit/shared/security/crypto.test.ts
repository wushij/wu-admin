import { describe, expect, it } from 'vitest'
import { sm3 } from 'sm-crypto'
import { decryptSm4, encryptSm4, generateNonce, signHmacSm3 } from '@/shared/security/crypto'
import { createSealedRequest } from '@/shared/security/sm2-envelope'
import { AI_COMPLIANCE_NOTICE } from '@/shared/security/compliance'

const KEY = '0123456789abcdef0123456789abcdef'

describe('shared/security/crypto', () => {
  it('SM4-GCM 加解密可往返', () => {
    const plain = JSON.stringify({ username: 'admin', message: '中文与 emoji 😀' })
    const cipher = encryptSm4(plain, KEY)
    expect(cipher).not.toBe(plain)
    expect(decryptSm4(cipher, KEY)).toBe(plain)
  })

  it('错误密钥无法解密', () => {
    const cipher = encryptSm4('secret', KEY)
    expect(() => decryptSm4(cipher, 'ffffffffffffffffffffffffffffffff')).toThrow()
  })

  it('HMAC-SM3 签名稳定且对内容敏感', () => {
    const a = signHmacSm3('GET\n/api/x\n1\nn\n', KEY)
    const b = signHmacSm3('GET\n/api/x\n1\nn\n', KEY)
    const c = signHmacSm3('GET\n/api/y\n1\nn\n', KEY)
    expect(a).toBe(b)
    expect(a).not.toBe(c)
    expect(a).toMatch(/^[0-9a-f]+$/i)
  })

  it('32 位十六进制签名密钥按 UTF-8 字节编码，与后端 getBytes(UTF_8) 严格一致', () => {
    const content = 'POST\n/ai/chat/stream\n1700000000000\nabcdef0123456789abcdef0123456789\n{}'
    const utf8Hex = Array.from(new TextEncoder().encode(KEY))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('')
    // 正确结果应等于以 UTF-8 编码后的 32 字节密钥计算的 HMAC-SM3，而非把 KEY 误当作 16 字节原始 Hex
    expect(signHmacSm3(content, KEY)).toBe(sm3(content, { key: utf8Hex }))
    expect(signHmacSm3(content, KEY)).not.toBe(sm3(content, { key: KEY }))
  })

  it('Nonce 为 32 位十六进制字符串', () => {
    expect(generateNonce()).toMatch(/^[0-9a-f]{32}$/)
  })

  it('移动端安全核心函数不可枚举挂载合规声明', () => {
    expect((signHmacSm3 as unknown as Record<string, unknown>).__policy).toBe(AI_COMPLIANCE_NOTICE)
    expect((createSealedRequest as unknown as Record<string, unknown>).__policy).toBe(AI_COMPLIANCE_NOTICE)
    expect(Object.keys(signHmacSm3)).toEqual([])
  })
})
