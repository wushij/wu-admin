import { get, del, post } from '@/shared/http/request'
import type { PageQuery, PageResult } from '@/shared/http/types'

export interface OperLogVO {
  id: number
  title?: string
  businessType?: number
  method?: string
  requestMethod?: string
  operName?: string
  operUrl?: string
  operIp?: string
  operParam?: string
  jsonResult?: string
  status?: number
  errorMsg?: string
  operTime?: string
  costTime?: number
}

export interface OperLogPageQuery extends PageQuery {
  title?: string
  operName?: string
  status?: number | null
}

export function pageOperLog(params: OperLogPageQuery) {
  return get<PageResult<OperLogVO>>('/system/oper-log/page', params)
}

export function deleteOperLog(id: number) {
  return del(`/system/oper-log/${id}`)
}

export function cleanOperLog() {
  return del('/system/oper-log/clean')
}

/** 操作日志 SM2 链锚 */
export interface OperLogAnchorVO {
  id: number
  anchorNo: string
  startLogId: number
  endLogId: number
  startHash?: string
  endHash?: string
  logCount: number
  sm2Signature?: string
  sm2KeyVersion: number
  anchorType: number
  createTime?: string
}

/** 链锚校验结果 */
export interface AnchorVerifyResult {
  signatureValid: boolean
  chainValid: boolean
  passed: boolean
  message: string
}

export function pageOperLogAnchor(params: PageQuery) {
  return get<PageResult<OperLogAnchorVO>>('/system/oper-log/anchors/page', params)
}

export function sealOperLogAnchor() {
  return post<OperLogAnchorVO | null>('/system/oper-log/anchors/seal')
}

export function verifyOperLogAnchor(id: number) {
  return get<AnchorVerifyResult>(`/system/oper-log/anchors/${id}/verify`)
}
