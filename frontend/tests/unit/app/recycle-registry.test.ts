import { describe, expect, it } from 'vitest'
import { setupRecycleContributors } from '@/app/recycle-registry'
import { getRecycleContributors, resetRecycleContributors } from '@/shared/contracts/recycle'

describe('回收站 SPI 装配', () => {
  it('装配后覆盖 14 类软删资源', () => {
    resetRecycleContributors()
    setupRecycleContributors()
    const keys = getRecycleContributors().map((item) => item.key)
    expect(keys).toHaveLength(14)
    expect(keys).toEqual(
      expect.arrayContaining([
        'user',
        'role',
        'menu',
        'dept',
        'post',
        'ticket',
        'approval',
        'dict',
        'dictData',
        'announce',
        'job',
        'jobLog',
        'file',
        'gen',
      ]),
    )
  })
})
