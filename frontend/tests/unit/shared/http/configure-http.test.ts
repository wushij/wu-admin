import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { AxiosResponse } from 'axios'

const mockGet = vi.fn()
const mockPost = vi.fn()

type ResponseSuccess = (response: AxiosResponse) => unknown
type ResponseError = (error: unknown) => Promise<never>

let responseSuccess: ResponseSuccess
let responseError: ResponseError

vi.mock('axios', () => ({
  default: {
    create: vi.fn(() => ({
      get: mockGet,
      post: mockPost,
      put: vi.fn(),
      delete: vi.fn(),
      interceptors: {
        request: { use: vi.fn() },
        response: {
          use: vi.fn((onFulfilled: ResponseSuccess, onRejected: ResponseError) => {
            responseSuccess = onFulfilled
            responseError = onRejected
          }),
        },
      },
    })),
  },
}))

vi.mock('element-plus', () => ({
  ElMessage: {
    error: vi.fn(),
    warning: vi.fn(),
  },
}))

async function loadHttpModule() {
  return import('@/shared/http/request')
}

describe('configureHttp 回调注入', () => {
  beforeEach(async () => {
    vi.resetModules()
    vi.clearAllMocks()
    await loadHttpModule()
  })

  it('401 响应时触发组合根注入的 onUnauthorized', async () => {
    const onUnauthorized = vi.fn()
    const { configureHttp } = await loadHttpModule()
    configureHttp({ onUnauthorized })

    await expect(
      responseSuccess({
        data: { code: 401, message: '未授权' },
        config: { url: '/system/user/list' },
      } as AxiosResponse),
    ).rejects.toThrow('未授权')

    expect(onUnauthorized).toHaveBeenCalledTimes(1)
  })

  it('HTTP 401 错误响应同样触发 onUnauthorized', async () => {
    const onUnauthorized = vi.fn()
    const { configureHttp } = await loadHttpModule()
    configureHttp({ onUnauthorized })

    await expect(
      responseError({
        response: { status: 401, data: { msg: '未登录' } },
        config: { url: '/system/user/list' },
      }),
    ).rejects.toBeDefined()

    expect(onUnauthorized).toHaveBeenCalledTimes(1)
  })

  it('未注入回调时 401 静默降级，不抛回调异常', async () => {
    await expect(
      responseSuccess({
        data: { code: 401, message: '未授权' },
        config: { url: '/system/user/list' },
      } as AxiosResponse),
    ).rejects.toThrow('未授权')
  })
})
