/** 文件记录契约（L0，供 shared/ui 头像与各业务模块复用，避免 shared → platform 反向依赖） */
export interface FileRecord {
  id?: number
  name?: string
  originalName?: string
  url?: string
  filePath?: string
  bucketName?: string
  fileType?: string
  size?: number
  fileSize?: number
  fileSuffix?: string
  storageType?: string
  groupId?: number
  createTime?: string
}
