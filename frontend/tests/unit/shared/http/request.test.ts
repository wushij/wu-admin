import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios'

const mockPush = vi.fn()
const mockGet = vi.fn()
const mockPost = vi.fn()
const mockServiceInvoke = vi.fn()
const mockLogout = vi.fn()
// 模拟组合根注入的 401 处理：清会话 + 跳转登录页
const mockOnUnauthorized = vi.fn(() => {
  mockLogout()
  mockPush('/login')
})

type RequestInterceptor = (config: InternalAxiosRequestConfig) => InternalAxiosRequestConfig | Promise<InternalAxiosRequestConfig>
type ResponseInterceptor = (response: AxiosResponse) => unknown
type ResponseErrorInterceptor = (error: unknown) => Promise<never>

let requestInterceptor: RequestInterceptor
let responseSuccess: ResponseInterceptor
let responseError: ResponseErrorInterceptor

vi.mock('axios', () => ({
  default: {
    create: vi.fn(() => {
      const instance = Object.assign(
        (...args: unknown[]) => mockServiceInvoke(...args),
        {
          get: mockGet,
          post: mockPost,
          put: vi.fn(),
          delete: vi.fn(),
          interceptors: {
            request: {
              use: vi.fn((fn: RequestInterceptor) => {
                requestInterceptor = fn
              }),
            },
            response: {
              use: vi.fn((onFulfilled: ResponseInterceptor, onRejected: ResponseErrorInterceptor) => {
                responseSuccess = onFulfilled
                responseError = onRejected
              }),
            },
          },
        },
      )
      return instance
    }),
  },
}))

const mockElMessageError = vi.fn()
const mockElMessageWarning = vi.fn()
vi.mock('element-plus', () => ({
  ElMessage: {
    error: mockElMessageError,
    warning: mockElMessageWarning,
  },
}))

async function loadRequestModule() {
  return import('@/shared/http/request')
}

describe('request', () => {
  beforeEach(async () => {
    vi.resetModules()
    vi.clearAllMocks()
    mockGet.mockResolvedValue({ code: 200, data: { ok: true } })
    mockPost.mockResolvedValue({ code: 200, data: null })
    const mod = await loadRequestModule()
    mod.configureHttp({
      isLoggedIn: () => true,
      onUnauthorized: mockOnUnauthorized,
    })
  })

  describe('get / post helpers', () => {
    it('get forwards url, params and config to axios instance', async () => {
      const { get } = await loadRequestModule()
      await get('/demo', { pageNo: 1 }, { timeout: 1000 })
      expect(mockGet).toHaveBeenCalledWith('/demo', {
        timeout: 1000,
        params: { pageNo: 1 },
      })
    })

    it('post forwards body and config', async () => {
      const { post } = await loadRequestModule()
      await post('/demo', { name: 'a' }, { headers: { 'X-Test': '1' } })
      expect(mockPost).toHaveBeenCalledWith(
        '/demo',
        { name: 'a' },
        { headers: { 'X-Test': '1' } },
      )
    })
  })

  describe('request interceptor', () => {
    it('passes config through without Authorization header', async () => {
      const config = { url: '/system/user/list', headers: {} } as InternalAxiosRequestConfig
      const result = await requestInterceptor(config)
      expect(result.headers!['Authorization']).toBeUndefined()
    })

    it('does not trigger session-sign-init for /auth/sm2-public-key', async () => {
      const config = { url: '/auth/sm2-public-key', headers: {} } as InternalAxiosRequestConfig
      const result = await requestInterceptor(config)
      expect(result.headers!['X-Timestamp']).toBeDefined()
      expect(mockPost).not.toHaveBeenCalled()
    })

    it('suppresses toast when /auth/info probe fails session-sign-init while unauthenticated', async () => {
      const mod = await loadRequestModule()
      mod.configureHttp({
        isLoggedIn: () => false,
        onUnauthorized: mockOnUnauthorized,
      })
      mockPost.mockRejectedValueOnce(new Error('401'))

      let caught: unknown
      try {
        await requestInterceptor({ url: '/auth/info', headers: {} } as InternalAxiosRequestConfig)
      } catch (err) {
        caught = err
      }
      expect(caught).toBeInstanceOf(Error)
      await expect(responseError(caught)).rejects.toBe(caught)
      expect(mockOnUnauthorized).toHaveBeenCalled()
      expect(mockElMessageError).not.toHaveBeenCalled()
    })

    it('shows toast when /auth/info fails session-sign-init after already logged in', async () => {
      mockPost.mockRejectedValueOnce(new Error('401'))

      let caught: unknown
      try {
        await requestInterceptor({ url: '/auth/info', headers: {} } as InternalAxiosRequestConfig)
      } catch (err) {
        caught = err
      }
      expect(caught).toBeInstanceOf(Error)
      await expect(responseError(caught)).rejects.toBe(caught)
      expect(mockElMessageError).toHaveBeenCalledWith('安全会话已失效，请重新登录')
    })

    it('keeps session intact when session-sign-init fails due to network or 5xx', async () => {
      mockPost.mockRejectedValueOnce({ response: { status: 502 }, message: 'Bad Gateway' })

      let caught: unknown
      try {
        await requestInterceptor({ url: '/system/user/list', headers: {} } as InternalAxiosRequestConfig)
      } catch (err) {
        caught = err
      }
      expect(caught).toBeInstanceOf(Error)
      expect(mockOnUnauthorized).not.toHaveBeenCalled()
      await expect(responseError(caught)).rejects.toBe(caught)
      expect(mockElMessageError).toHaveBeenCalledWith('网络连接异常或安全服务暂不可用，请稍后重试')
    })
  })

  describe('response interceptor', () => {
    it('returns body when code is success', async () => {
      const body = { code: 200, data: { id: 1 } }
      const result = await responseSuccess({ data: body, config: { url: '/x' } } as AxiosResponse)
      expect(result).toEqual(body)
    })

    it('passes binary blob response through without unwrapping code', async () => {
      const fileBlob = new Blob(['pdf-binary'], { type: 'application/octet-stream' })
      const rawResp = {
        data: fileBlob,
        headers: { 'content-type': 'application/octet-stream' },
        config: { url: '/system/ticket/attachment/download/1', responseType: 'blob' },
      } as unknown as AxiosResponse
      const result = await responseSuccess(rawResp)
      expect(result).toBe(rawResp)
    })

    it('getBlob forwards responseType blob to axios instance', async () => {
      const { getBlob } = await loadRequestModule()
      await getBlob('/system/ticket/attachment/download/9')
      expect(mockGet).toHaveBeenCalledWith('/system/ticket/attachment/download/9', {
        params: undefined,
        responseType: 'blob',
      })
    })

    it('serializeQueryParams encodes spaces as %20 and literal + as %2B', async () => {
      const { serializeQueryParams } = await loadRequestModule()
      expect(serializeQueryParams({ cronExpression: '0 0/5 * * * ?', tag: 'a+b' })).toBe(
        'cronExpression=0%200%2F5%20*%20*%20*%20%3F&tag=a%2Bb',
      )
      expect(serializeQueryParams({ ids: [1, 2], empty: undefined })).toBe('ids=1&ids=2')
    })

    it('redirects to login on 401 for protected routes', async () => {
      await expect(
        responseSuccess({
          data: { code: 401, message: '未授权' },
          config: { url: '/system/user/list' },
        } as AxiosResponse),
      ).rejects.toThrow('未授权')
      expect(mockOnUnauthorized).toHaveBeenCalled()
      expect(mockLogout).toHaveBeenCalled()
      expect(mockPush).toHaveBeenCalledWith('/login')
      expect(mockElMessageError).toHaveBeenCalledWith('登录已过期，请重新登录')
    })

    it('shows auth error without redirect on public login 401', async () => {
      await expect(
        responseSuccess({
          data: { code: 401, message: '账号或密码错误' },
          config: { url: '/auth/login' },
        } as AxiosResponse),
      ).rejects.toThrow('账号或密码错误')
      expect(mockPush).not.toHaveBeenCalled()
      expect(mockElMessageError).toHaveBeenCalledWith('账号或密码错误')
    })

    it('rejects 403 and shows permission toast', async () => {
      await expect(
        responseSuccess({
          data: { code: 403, message: '权限不足' },
          config: { url: '/system/role/list' },
        } as AxiosResponse),
      ).rejects.toThrow('权限不足')
      expect(mockElMessageError).toHaveBeenCalledWith('权限不足')
    })

    it('respects silent403 and skips toast', async () => {
      await expect(
        responseSuccess({
          data: { code: 403, message: '权限不足' },
          config: { url: '/system/role/list', silent403: true },
        } as AxiosResponse),
      ).rejects.toThrow('权限不足')
      expect(mockElMessageError).not.toHaveBeenCalled()
    })
  })

  describe('response error interceptor', () => {
    it('shows network error when no response', async () => {
      await expect(responseError({ message: 'Network Error' })).rejects.toBeDefined()
      expect(mockElMessageError).toHaveBeenCalledWith('网络异常，请检查网络连接')
    })

    it('handles HTTP 401 on protected route', async () => {
      await expect(
        responseError({
          response: { status: 401, data: { msg: '未登录' } },
          config: { url: '/system/user/list' },
        }),
      ).rejects.toBeDefined()
      expect(mockOnUnauthorized).toHaveBeenCalled()
      expect(mockLogout).toHaveBeenCalled()
      expect(mockPush).toHaveBeenCalledWith('/login')
    })

    it('clears SM2 public key cache, strips stale security headers and retries once on HTTP 403 X-Sm2-Key-Expired', async () => {
      mockServiceInvoke.mockResolvedValueOnce({ code: 200, data: { ok: true } })
      const cfg = {
        url: '/auth/login',
        _rawBody: { username: 'admin' },
        data: 'old-cipher',
        headers: {
          'X-Encrypted': '1',
          'X-Encrypted-Payload': 'SM2-SM4-GCM',
          'X-Sm2-Envelope': 'old-envelope',
          'X-Sm2-Key-Version': '1',
          'X-Signature': 'old-sig',
        },
      }
      const result = await responseError({
        response: {
          status: 403,
          headers: { 'x-sm2-key-expired': '1' },
          data: { code: 403, message: 'SM2 密钥版本已过期' },
        },
        config: cfg,
      })
      expect(result).toEqual({ code: 200, data: { ok: true } })
      expect(mockServiceInvoke).toHaveBeenCalledTimes(1)
      expect(cfg.data).toEqual({ username: 'admin' })
      expect(cfg.headers['X-Encrypted']).toBeUndefined()
      expect(cfg.headers['X-Sm2-Envelope']).toBeUndefined()
      expect(cfg.headers['X-Signature']).toBeUndefined()
    })

    it('does not loop infinitely when X-Sm2-Key-Expired already retried once', async () => {
      await expect(
        responseError({
          response: {
            status: 403,
            headers: { 'X-Sm2-Key-Expired': '1' },
            data: { code: 403, message: 'SM2 密钥版本已过期' },
          },
          config: { url: '/auth/login', _isRetrySm2Key: true },
        }),
      ).rejects.toBeDefined()
      expect(mockServiceInvoke).not.toHaveBeenCalled()
      expect(mockElMessageError).toHaveBeenCalledWith('SM2 密钥版本已过期')
    })
  })
})
