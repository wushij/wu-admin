import { describe, expect, it } from 'vitest'
import { sm2 } from 'sm-crypto'
import {
  buildRequestAad,
  buildResponseAad,
  createSealedRequest,
  decryptSealedResponse,
  deriveEnvelopeSubKeys,
  type Sm2PublicKeyInfo,
} from '@/shared/security/sm2-envelope'
import { sm4GcmEncrypt } from '@/shared/security/sm4'

describe('shared/security/sm2-envelope', () => {
  it('会话种子派生出请求/响应双向子密钥', () => {
    const seed = new Uint8Array(32).fill(7)
    const { requestKey16, responseKey16 } = deriveEnvelopeSubKeys(seed)
    expect(requestKey16).toHaveLength(16)
    expect(responseKey16).toHaveLength(16)
    expect(requestKey16).not.toBe(responseKey16)
  })

  it('请求与响应 AAD 可复现且互不相同', () => {
    const a = buildRequestAad('POST', '/auth/login', 1700000000000, 'nonce', 1)
    const b = buildRequestAad('POST', '/auth/login', 1700000000000, 'nonce', 1)
    const c = buildResponseAad('POST', '/auth/login', 1700000000000, 'nonce', 1)
    expect(Array.from(a)).toEqual(Array.from(b))
    expect(Array.from(a)).not.toEqual(Array.from(c))
  })

  it('SM2 信封封装后可解出服务端响应', () => {
    const { publicKey } = sm2.generateKeyPairHex()
    const keyInfo: Sm2PublicKeyInfo = {
      enabled: true,
      keyVersion: 1,
      publicKey,
      protocol: 'SM2-SM4-GCM',
    }
    const sealed = createSealedRequest({
      method: 'POST',
      signedPath: '/auth/login',
      plainJson: JSON.stringify({ username: 'admin' }),
      publicKeyHex: keyInfo.publicKey,
      keyVersion: keyInfo.keyVersion,
      timestamp: 1700000000000,
      nonce: '0123456789abcdef0123456789abcdef',
    })

    expect(sealed.cipherBody).toBeTruthy()
    expect(sealed.envelopeHex.startsWith('04')).toBe(true)

    const responsePlain = JSON.stringify({ code: 200, data: { token: 't' } })
    const responseCipher = sm4GcmEncrypt(sealed.responseKey16, responsePlain, undefined, sealed.responseAad)
    expect(decryptSealedResponse(sealed, responseCipher)).toBe(responsePlain)
  })

  it('空响应体返回空字符串', () => {
    const { publicKey } = sm2.generateKeyPairHex()
    const sealed = createSealedRequest({
      method: 'GET',
      signedPath: '/x',
      plainJson: '{}',
      publicKeyHex: publicKey,
      keyVersion: 1,
      timestamp: 1,
      nonce: 'n',
    })
    expect(decryptSealedResponse(sealed, '')).toBe('')
  })

  it('非法 SM2 公钥直接抛错（Fail-Closed）', () => {
    expect(() =>
      createSealedRequest({
        method: 'POST',
        signedPath: '/x',
        plainJson: '{}',
        publicKeyHex: 'not-a-key',
        keyVersion: 1,
        timestamp: 1,
        nonce: 'n',
      }),
    ).toThrow('SM2 公钥格式无效')
  })
})
