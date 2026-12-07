import axios from 'axios'
import { ElMessage } from 'element-plus'

/**
 * 列表导出契约（模块路径 / 文件名 / 鉴权下载）。
 *
 * <p>从 api/system/export 与 utils/exportDownload 归拢到 shared/contracts，
 * 支撑 shared/ui 的通用导出按钮，消除 iam ↔ support 的跨模块依赖环。</p>
 */

export type ExportModule =
  | 'user'
  | 'login-log'
  | 'oper-log'
  | 'ticket'
  | 'approval'
  | 'api-access'
  | 'online-user'

const MODULE_PATH: Record<ExportModule, string> = {
  user: '/system/export/user',
  'login-log': '/system/export/login-log',
  'oper-log': '/system/export/oper-log',
  ticket: '/system/export/ticket',
  approval: '/system/export/approval',
  'api-access': '/monitor/api-access/export',
  'online-user': '/monitor/online/export',
}

const MODULE_LABEL: Record<ExportModule, string> = {
  user: '用户列表',
  'login-log': '登录日志',
  'oper-log': '操作日志',
  ticket: '工单列表',
  approval: '审批单列表',
  'api-access': 'API访问日志',
  'online-user': '在线用户',
}

export function getExportPath(module: ExportModule): string {
  return MODULE_PATH[module]
}

export function getExportLabel(module: ExportModule): string {
  return MODULE_LABEL[module]
}

export type ExportQueryParams = Record<string, string | number | boolean | null | undefined>

export type ExportFormat = 'xlsx' | 'csv'
export type ExportScope = 'filtered' | 'page'

export interface ListExportOptions {
  url: string
  params?: ExportQueryParams
  format?: ExportFormat
  scope?: ExportScope
  defaultFilename?: string
}

export function buildExportFilename(module: ExportModule, format: ExportFormat, scope: ExportScope): string {
  const label = MODULE_LABEL[module]
  const scopeLabel = scope === 'page' ? '当前页' : '筛选结果'
  const ext = format === 'csv' ? 'csv' : 'xlsx'
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  const ts = `${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}_${pad(now.getHours())}${pad(now.getMinutes())}${pad(now.getSeconds())}`
  return `${label}_${scopeLabel}_${ts}.${ext}`
}

const EXPORT_MAX_ROWS = 10_000

/** 从 Content-Disposition 解析文件名 */
function parseFilename(disposition: string | undefined): string | null {
  if (!disposition) return null
  const utf8Match = disposition.match(/filename\*=UTF-8''([^;]+)/i)
  if (utf8Match?.[1]) {
    try {
      return decodeURIComponent(utf8Match[1])
    } catch {
      return utf8Match[1]
    }
  }
  const plainMatch = disposition.match(/filename="?([^";]+)"?/i)
  return plainMatch?.[1] ?? null
}

function triggerBrowserDownload(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

/** 判断 blob 是否为后端 JSON 错误体 */
async function tryParseErrorBlob(blob: Blob): Promise<string | null> {
  if (!blob.type.includes('json') && blob.size > 512) {
    return null
  }
  try {
    const text = await blob.text()
    const json = JSON.parse(text) as { code?: number; msg?: string; message?: string }
    if (json && typeof json === 'object' && json.code !== undefined && json.code !== 200) {
      return json.msg || json.message || '导出失败'
    }
  } catch {
    // 非 JSON，视为正常文件
  }
  return null
}

/**
 * 带鉴权下载导出文件（不走 JSON 拦截器，需原始 Blob 响应）。
 */
export async function downloadListExport(options: ListExportOptions): Promise<void> {
  const { url, params = {}, format = 'xlsx', scope = 'filtered', defaultFilename = 'export.xlsx' } = options
  const query: Record<string, string | number> = {
    format,
    scope,
  }
  for (const [key, value] of Object.entries(params)) {
    if (value === null || value === undefined || value === '') continue
    query[key] = value as string | number
  }

  const res = await axios.get(`/api${url}`, {
    params: query,
    responseType: 'blob',
    withCredentials: true,
    timeout: 120_000,
  })

  const blob = res.data as Blob
  const errMsg = await tryParseErrorBlob(blob)
  if (errMsg) {
    ElMessage.error(errMsg)
    throw new Error(errMsg)
  }

  const filename = parseFilename(res.headers['content-disposition']) || defaultFilename
  triggerBrowserDownload(blob, filename)
}

export { EXPORT_MAX_ROWS }
