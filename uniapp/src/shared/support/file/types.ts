/** 子域领域类型（从上帝类型文件拆解） */

export interface FilePageQuery {
  pageNo?: number
  pageSize?: number
  originalName?: string
  fileCategory?: string
  /** 指定分组 ID；与 ungrouped 互斥 */
  groupId?: number
  /** 仅查询未分组文件 */
  ungrouped?: boolean
}
