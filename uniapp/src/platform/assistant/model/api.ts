import type { ApiResult, PageResult } from '@/shared/http/types'
import http, { get, post, put, del } from '@/shared/http/client'
import type {
  AiModelVO,
  AiModelSaveDTO,
  AiModelTestDTO,
  AiModelModelsDTO,
  AiModelPageQuery,
} from './types'

export function pageAiModel(params: AiModelPageQuery) {
  return get<PageResult<AiModelVO>>('/system/ai-model/page', params)
}

export function getAiModel(id: number) {
  return get<AiModelVO>(`/system/ai-model/${id}`)
}

export function createAiModel(data: AiModelSaveDTO) {
  return post('/system/ai-model', data)
}

export function updateAiModel(data: AiModelSaveDTO) {
  return put('/system/ai-model', data)
}

export function deleteAiModel(id: number) {
  return del(`/system/ai-model/${id}`)
}

export function setDefaultAiModel(id: number) {
  return put(`/system/ai-model/${id}/default`)
}

/** 连通性测试，返回延迟毫秒数（耗时较长，放宽超时） */
export function testAiModel(data: AiModelTestDTO) {
  return http.post('/system/ai-model/test', data as unknown as Record<string, unknown>, {
    timeout: 40000,
  }) as unknown as Promise<ApiResult<number>>
}

/** 拉取供应商可用模型列表，供表单「获取模型」使用 */
export function listAiModels(data: AiModelModelsDTO) {
  return http.post('/system/ai-model/models', data as unknown as Record<string, unknown>, {
    timeout: 30000,
  }) as unknown as Promise<ApiResult<string[]>>
}
