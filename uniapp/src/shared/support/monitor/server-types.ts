/** 子域领域类型（从上帝类型文件拆解） */

export interface ServerInfo {
  cpu?: {
    name?: string
    arch?: string
    availableProcessors?: number
    systemLoadAverage?: number | null
    systemCpuPercent?: number | null
    processCpuPercent?: number | null
  }
  memory?: {
    heapInit?: string
    heapUsed?: string
    heapMax?: string
    heapCommitted?: string
    nonHeapUsed?: string
    heapUsedPercent?: number
    physicalUsedPercent?: number | null
    physicalTotal?: string
    physicalFree?: string
    physicalUsed?: string
  }
  jvm?: {
    name?: string
    vendor?: string
    version?: string
    specVersion?: string
    startTime?: string
    uptime?: string
    uptimeMillis?: number
  }
  sys?: {
    hostName?: string
    hostAddress?: string
    osName?: string
    osVersion?: string
    userDir?: string
    javaVersion?: string
  }
  disks?: Array<{ path?: string; usedPercent?: number; used?: string; total?: string; free?: string }>
}
