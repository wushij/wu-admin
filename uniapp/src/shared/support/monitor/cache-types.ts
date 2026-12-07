/** 子域领域类型（从上帝类型文件拆解） */

export interface CacheStats {
  usedMemory?: number
  maxMemory?: number
  maxMemoryConfigured?: boolean
  systemMemory?: number
  usedMemoryHuman?: string
  hitRate?: number | null
  cumulativeHitRate?: number | null
  connectedClients?: number
  ops?: number
  keyspaceHits?: number
  keyspaceMisses?: number
}

export interface CacheInfo {
  redisVersion?: string
  redisMode?: string
  os?: string
  tcpPort?: number
  uptimeInDays?: number
  connectedClients?: number
  dbSize?: number
  usedMemoryHuman?: string
  usedMemoryPeakHuman?: string
  totalCommandsProcessed?: number
  instantaneousOpsPerSec?: number
}

export interface CacheKeyItem {
  key: string
  type?: string
  ttl?: number
}

export interface CacheKeysResult {
  items: CacheKeyItem[]
  count: number
  limit?: number
  truncated?: boolean
}

export interface CacheValueDetail {
  key: string
  type: string
  ttl: number
  value: unknown
}
