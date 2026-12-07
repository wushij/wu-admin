import { get, del } from '@/shared/http/client'

import type { CacheInfo, CacheKeysResult, CacheStats, CacheValueDetail } from './cache-types'



export function getCacheStats() {

  return get<CacheStats>('/monitor/cache/stats')

}



export function getCacheInfo() {

  return get<CacheInfo>('/monitor/cache/info')

}



export function scanCacheKeys(pattern = '*', limit = 200) {

  return get<CacheKeysResult>('/monitor/cache/keys', { pattern, limit })

}



export function getCacheValue(key: string) {

  return get<CacheValueDetail>('/monitor/cache/value', { key })

}



export function deleteCacheKey(key: string) {

  return del<boolean>('/monitor/cache', { params: { key } })

}


