import { beforeEach, describe, expect, it } from 'vitest'
import { fileDisplayUrl, withTokenQuery } from '@/shared/http/file-url'
import { STORAGE_KEYS } from '@/shared/contracts/storage-keys'

describe('shared/http/file-url', () => {
  beforeEach(() => {
    uni.removeStorageSync(STORAGE_KEYS.TOKEN)
  })

  it('无 Token 时原样返回', () => {
    expect(withTokenQuery('/api/file/1')).toBe('/api/file/1')
  })

  it('有 Token 时追加 Authorization 查询参数', () => {
    uni.setStorageSync(STORAGE_KEYS.TOKEN, 'token-123')
    expect(withTokenQuery('/api/file/1')).toBe('/api/file/1?Authorization=token-123')
    expect(withTokenQuery('/api/file/1?a=1')).toBe('/api/file/1?a=1&Authorization=token-123')
  })

  it('空 URL 返回空字符串', () => {
    expect(withTokenQuery('')).toBe('')
    expect(fileDisplayUrl('')).toBe('')
  })

  it('fileDisplayUrl 为相对路径补 /api 前缀', () => {
    uni.setStorageSync(STORAGE_KEYS.TOKEN, 't')
    expect(fileDisplayUrl('files/a.png')).toBe('/api/files/a.png?Authorization=t')
  })
})
