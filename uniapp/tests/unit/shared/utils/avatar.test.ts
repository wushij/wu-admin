import { describe, expect, it } from 'vitest'
import { avatarFallback, groupAvatarColor } from '@/shared/utils/avatar'

describe('shared/utils/avatar', () => {
  it('头像兜底取首字符并大写', () => {
    expect(avatarFallback('alice')).toBe('A')
    expect(avatarFallback('张三')).toBe('张')
    expect(avatarFallback('')).toBe('U')
    expect(avatarFallback(null)).toBe('U')
  })

  it('群头像颜色稳定且来自固定色板', () => {
    const colors = new Set([
      groupAvatarColor('研发群'),
      groupAvatarColor('研发群'),
      groupAvatarColor('运营群'),
    ])
    expect(colors.size).toBeLessThanOrEqual(2)
    expect(groupAvatarColor('研发群')).toBe(groupAvatarColor('研发群'))
    expect(groupAvatarColor('')).toMatch(/^#[0-9a-f]{6}$/i)
  })
})
