import { describe, expect, it } from 'vitest'
import { getRecycleContributors, registerRecycleContributors, type RecycleContributor } from '@/shared/contracts/recycle'

function makeContributor(key: string): RecycleContributor {
  return {
    key,
    label: key,
    theme: key,
    icon: 'notes-o',
    listPerm: 'system:test:list',
    deletePerm: 'system:test:delete',
    titleField: 'name',
    detailFields: [],
    fetchPage: async () => ({ data: { list: [], total: 0 } }),
    restore: async () => true,
    deletePermanent: async () => true,
  }
}

describe('shared/contracts/recycle', () => {
  it('注册后可读取贡献项', () => {
    registerRecycleContributors([makeContributor('alpha')])
    expect(getRecycleContributors().some((c) => c.key === 'alpha')).toBe(true)
  })

  it('相同 key 后注册覆盖先注册', () => {
    registerRecycleContributors([makeContributor('beta')])
    const next = { ...makeContributor('beta'), label: '覆盖后标签' }
    registerRecycleContributors([next])
    const found = getRecycleContributors().filter((c) => c.key === 'beta')
    expect(found).toHaveLength(1)
    expect(found[0].label).toBe('覆盖后标签')
  })
})
