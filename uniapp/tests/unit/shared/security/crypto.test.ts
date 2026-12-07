import { describe, expect, it } from 'vitest'
import { decryptSm4, encryptSm4, generateNonce, signHmacSm3 } from '@/shared/security/crypto'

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

  it('Nonce 为 32 位十六进制字符串', () => {
    expect(generateNonce()).toMatch(/^[0-9a-f]{32}$/)
  })
})
