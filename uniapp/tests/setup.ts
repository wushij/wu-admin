import { vi } from 'vitest'

const storage = new Map<string, unknown>()

const uniMock = {
  getStorageSync: vi.fn((key: string) => (storage.has(key) ? storage.get(key) : '')),
  setStorageSync: vi.fn((key: string, value: unknown) => {
    storage.set(key, value)
  }),
  removeStorageSync: vi.fn((key: string) => {
    storage.delete(key)
  }),
  clearStorageSync: vi.fn(() => storage.clear()),
  showToast: vi.fn(),
  hideToast: vi.fn(),
  showLoading: vi.fn(),
  hideLoading: vi.fn(),
  reLaunch: vi.fn(),
  redirectTo: vi.fn(),
  navigateTo: vi.fn(),
  switchTab: vi.fn(),
  navigateBack: vi.fn(),
  arrayBufferToBase64: vi.fn((buffer: ArrayBuffer) => Buffer.from(buffer).toString('base64')),
  base64ToArrayBuffer: vi.fn((value: string) => {
    const buf = Buffer.from(value, 'base64')
    return buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength)
  }),
}

vi.stubGlobal('uni', uniMock)
vi.stubGlobal('getCurrentPages', vi.fn(() => []))
vi.stubGlobal('getApp', vi.fn(() => ({})))

export { uniMock, storage }
