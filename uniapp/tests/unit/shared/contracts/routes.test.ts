import { describe, expect, it } from 'vitest'
import { ROUTES, ROUTE_META, getRouteMeta } from '@/shared/contracts/routes'

describe('shared/contracts/routes', () => {
  it('所有路由路径唯一', () => {
    const paths = Object.values(ROUTES).flatMap((group) => Object.values(group))
    expect(new Set(paths).size).toBe(paths.length)
  })

  it('每个路由都有 ROUTE_META 元数据', () => {
    for (const group of Object.values(ROUTES)) {
      for (const path of Object.values(group)) {
        expect(ROUTE_META[path], `缺少元数据：${path}`).toBeTruthy()
      }
    }
  })

  it('Tab 页与认证页标记正确', () => {
    expect(getRouteMeta(ROUTES.TABS.HOME)?.isTab).toBe(true)
    expect(getRouteMeta(ROUTES.AUTH.LOGIN)?.isAuth).toBe(true)
    expect(getRouteMeta(ROUTES.AUTH.LOGIN)?.isTab).toBeUndefined()
  })

  it('二级页具备父级与浅栈重建标记', () => {
    const meta = getRouteMeta(ROUTES.IAM.USER_DETAIL)
    expect(meta?.parent).toBe(ROUTES.IAM.USER_LIST)
    expect(meta?.needsStackRebuild).toBe(true)

    const payMeta = getRouteMeta(ROUTES.PAYMENT.RECORDS)
    expect(payMeta?.parent).toBe(ROUTES.CONFIG.SETTINGS)
    expect(payMeta?.needsStackRebuild).toBe(true)
  })

  it('选择器页标记 isPicker', () => {
    expect(getRouteMeta(ROUTES.IAM.USER_SELECT)?.isPicker).toBe(true)
    expect(getRouteMeta(ROUTES.IAM.ORG_TREE_SELECT)?.isPicker).toBe(true)
  })

  it('表单页标记 isForm', () => {
    expect(getRouteMeta(ROUTES.IAM.USER_EDIT)?.isForm).toBe(true)
    expect(getRouteMeta(ROUTES.WORKORDER.TICKET_CREATE)?.isForm).toBe(true)
    expect(getRouteMeta(ROUTES.IAM.USER_DETAIL)?.isForm).toBeUndefined()
  })

  it('无前导斜杠路径也能命中元数据', () => {
    expect(getRouteMeta('app/tabs/home/index')?.isTab).toBe(true)
  })
})
