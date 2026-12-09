import { describe, expect, it } from 'vitest'
import { registeredModules } from '@/app/router'

describe('模块自注册路由聚合', () => {
  it('聚合全部 8 个上下文模块', () => {
    const names = registeredModules.map((module) => module.name).sort()
    expect(names).toEqual([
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

  it('模块名与目录名一致且唯一', () => {
    const names = registeredModules.map((module) => module.name)
    expect(new Set(names).size).toBe(names.length)
  })

  it('业务路由 path 全局唯一', () => {
    const paths = registeredModules.flatMap((module) => module.routes ?? []).map((route) => route.path)
    expect(paths.length).toBeGreaterThan(0)
    expect(new Set(paths).size).toBe(paths.length)
  })

  it('全屏路由仅 iam 提供 login / register / forgot-password', () => {
    const publicPaths = registeredModules.flatMap((module) => module.publicRoutes ?? []).map((route) => route.path)
    expect(publicPaths.sort()).toEqual(['/forgot-password', '/login', '/register'])
  })
})
