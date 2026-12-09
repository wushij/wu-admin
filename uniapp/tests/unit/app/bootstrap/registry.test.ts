import { describe, expect, it } from 'vitest'
import { registeredModules, registeredQuickEntries, registerAllModules } from '@/app/bootstrap/registry'
import { getRecycleContributors } from '@/shared/contracts/recycle'
import { getWhiteRoutes } from '@/shared/contracts/white-list'

describe('app/bootstrap/registry', () => {
  it('聚合 8 个上下文模块', () => {
    expect(registeredModules.map((m) => m.name).sort()).toEqual([
      'assistant',
      'config',
      'iam',
      'messaging',
      'payment',
      'security',
      'support',
      'workorder',
    ])
  })

  it('工作台快捷入口共 22 个且按 order 升序', () => {
    expect(registeredQuickEntries).toHaveLength(22)
    const orders = registeredQuickEntries.map((e) => e.order)
    expect([...orders].sort((a, b) => a - b)).toEqual(orders)
  })

  it('注册回收站 SPI 12 项与白名单 3 条', () => {
    registerAllModules()
    expect(getRecycleContributors()).toHaveLength(12)
    expect(getWhiteRoutes()).toHaveLength(3)
  })
})
