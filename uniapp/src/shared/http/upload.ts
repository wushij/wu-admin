import { isApiSuccessCode } from '@/shared/http/api-response'
import { ROUTES } from '@/shared/contracts/routes'
import type { ApiResult } from '@/shared/http/types'
import { getToken, removeToken } from '@/shared/security/token'

import { resolveApiBaseUrl } from '@/shared/http/api-base'

const BASE_URL = resolveApiBaseUrl()

let lastForbiddenToastAt = 0

function handleUploadAuthError(code: number, message: string) {
  if (code === 401) {
    uni.showToast({ title: '登录已过期', icon: 'none' })
    removeToken()
    uni.reLaunch({ url: ROUTES.AUTH.LOGIN })
    return
  }
  if (code === 403) {
    const now = Date.now()
    if (now - lastForbiddenToastAt < 2000) return
    lastForbiddenToastAt = now
    uni.showToast({ title: message || '权限不足', icon: 'none' })
  }
}

/** 按 MIME 推断扩展名，兜底为 jpg（聊天/AI 附件压缩后均为图片） */
function extFromMime(mime: string): string {
  const sub = (mime || '').split('/')[1] || ''
  if (!sub) return 'jpg'
  const normalized = sub.toLowerCase().replace('jpeg', 'jpg').split('+')[0]
  return /^[a-z0-9]{2,5}$/.test(normalized) ? normalized : 'jpg'
}

/**
 * H5 端 canvas 压缩后通过原生 URL.createObjectURL 生成的 blob 地址，
 * uni.uploadFile 内部取不到文件名，会以「file-时间戳」无扩展名上传，
 * 导致后端扩展名校验失败（400 文件必须包含扩展名）。
 * 这里先取回 Blob 并包装成带扩展名的 File，再通过 files 字段上传。
 */
async function buildH5Files(
  filePath: string,
  fieldName: string,
): Promise<Array<{ name: string; file: File }> | null> {
  // #ifdef H5
  if (filePath.startsWith('blob:')) {
    try {
      const resp = await fetch(filePath)
      const blob = await resp.blob()
      const type = blob.type || 'image/jpeg'
      const file = new File([blob], `upload-${Date.now()}.${extFromMime(type)}`, { type })
      return [{ name: fieldName, file }]
    } catch {
      return null
    }
  }
  // #endif
  return null
}

export function uploadFile<T = unknown>(options: {
  url: string
  filePath: string
  name?: string
  formData?: Record<string, string>
}): Promise<ApiResult<T>> {
  return new Promise((resolve, reject) => {
    const token = getToken()
    const fieldName = options.name || 'file'
    const header = token ? { Authorization: token } : {}

    const send = (files?: Array<{ name: string; file: File }>) => {
      const payload = {
        url: `${BASE_URL}${options.url}`,
        filePath: options.filePath,
        name: fieldName,
        formData: options.formData,
        header,
        ...(files ? { files } : {}),
        success: (res: { data: string }) => {
          try {
            const body = JSON.parse(res.data) as ApiResult<T>
            if (isApiSuccessCode(body.code)) {
              resolve(body)
              return
            }
            const msg = body.message || body.msg || '上传失败'
            handleUploadAuthError(body.code, msg)
            reject(new Error(msg))
          } catch {
            reject(new Error('上传失败'))
          }
        },
        fail: (err: unknown) => reject(err),
      }
      uni.uploadFile(payload as unknown as UniApp.UploadFileOption)
    }

    void buildH5Files(options.filePath, fieldName)
      .then((files) => send(files ?? undefined))
      .catch(() => send())
  })
}
